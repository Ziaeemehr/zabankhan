import hmac
import io
import json
import os
import re
import shutil
import sys
import threading
import traceback
import wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest.mock import patch
from zipfile import is_zipfile

MODEL = "tts_models/multilingual/multi-dataset/xtts_v2"
SAMPLE_RATE = 24_000


def clean_for_tts(text):
    text = re.sub(r'[«»“”„‟"‹›\[\]{}()<>*_#~^|\\/=+@]', " ", text)
    text = re.sub(r"\s*[—–]+\s*", ", ", text)
    return re.sub(r"\s+", " ", text).strip()


def exit_on_stdin_close():
    while os.read(sys.stdin.fileno(), 4096):
        pass
    os._exit(0)


def load_model():
    os.environ["COQUI_TOS_AGREED"] = "1"
    os.environ.setdefault("PYTORCH_ENABLE_MPS_FALLBACK", "1")
    import torch
    from transformers.utils import import_utils

    # Coqui 0.27.5 requires TorchCodec at import time even for built-in
    # speakers, which use saved tensors. The WAV response uses stdlib wave.
    with patch.object(import_utils, "is_torchcodec_available", return_value=True):
        from TTS.api import TTS

    device = "cuda" if torch.cuda.is_available() else "mps" if torch.backends.mps.is_available() else "cpu"
    if model_home := os.environ.get("TTS_HOME"):
        model_dir = Path(model_home) / "tts" / MODEL.replace("/", "--")
        # Coqui can write hash.md5 before the speaker archive finishes downloading.
        if model_dir.is_dir() and not all(is_zipfile(model_dir / name) for name in ("model.pth", "speakers_xtts.pth")):
            shutil.rmtree(model_dir)
    return TTS(MODEL).to(device), device


def main(port):
    import numpy as np

    token = os.environ["XTTS_TOKEN"].encode("utf-8")
    if not token:
        raise ValueError("XTTS_TOKEN is empty")

    synthesis_lock = threading.Lock()

    class Handler(BaseHTTPRequestHandler):
        def reply(self, body, content_type="application/json"):
            self.send_response(200)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def parse_request(self):
            if not super().parse_request():
                return False
            supplied = self.headers.get("X-Token", "").encode("utf-8")
            if hmac.compare_digest(token, supplied):
                return True
            self.send_error(401)
            return False

        def do_GET(self):
            if self.path == "/health":
                self.reply(b'{"ok":true}')
            elif self.path == "/speakers":
                self.reply(json.dumps(speakers).encode("utf-8"))
            else:
                self.send_error(404)

        def do_POST(self):
            if self.path != "/synthesize":
                self.send_error(404)
                return
            try:
                size = int(self.headers.get("Content-Length", "0"))
                if not 0 < size <= 64 * 1024:
                    raise ValueError("Invalid request size")
                body = json.loads(self.rfile.read(size))
                text = body["text"].strip() if isinstance(body["text"], str) else ""
                speaker = body["speaker"]
                language = body["language"]
                rate = body["rate_percent"]
                if not text or speaker not in speakers or not isinstance(language, str) or type(rate) is not int or rate <= -100:
                    raise ValueError("Invalid synthesis parameters")
            except (TypeError, KeyError, ValueError):
                self.send_error(400)
                return

            text = clean_for_tts(text)
            if not re.search(r"\w", text):
                text = "."
            try:
                with synthesis_lock:
                    audio = tts.tts(text=text, speaker=speaker, language=language, speed=1 + rate / 100)
                samples = np.asarray(audio, dtype=np.float32).reshape(-1)
                pcm = (np.clip(samples, -1.0, 1.0) * 32767).astype("<i2")
                output = io.BytesIO()
                with wave.open(output, "wb") as wav:
                    wav.setnchannels(1)
                    wav.setsampwidth(2)
                    wav.setframerate(SAMPLE_RATE)
                    wav.writeframes(pcm.tobytes())
            except Exception:
                traceback.print_exc()
                self.send_error(500)
                return

            self.reply(output.getvalue(), "audio/wav")

    with ThreadingHTTPServer(("127.0.0.1", port), Handler, bind_and_activate=False) as server:
        server.server_bind()
        tts, device = load_model()
        speakers = list(tts.synthesizer.tts_model.speaker_manager.speakers)
        server.server_activate()
        print(f"XTTS ready on {device}", flush=True)
        server.serve_forever()


if __name__ == "__main__":
    threading.Thread(target=exit_on_stdin_close, daemon=True).start()
    if sys.argv[1] == "--download":
        load_model()
    else:
        main(int(sys.argv[1]))
