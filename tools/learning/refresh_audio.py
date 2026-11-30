#!/usr/bin/env python3
"""Stage varied recordings for an existing level manifest without changing published files.

Usage: refresh_audio.py PACK_JSON EXISTING_AUDIO_DIR OUTPUT_DIR --language LANGUAGE
By default only existing turns are refreshed. Use --include-missing for a new
complete-pack release; older packs may lack the added lesson IDs.
Reruns resume verified output clips; copy output into the content repo after validation.
"""
import argparse
import base64
import hashlib
import json
import pathlib
from synth_audio import post, voice_for


def digest(data):
    return hashlib.sha256(data).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pack', type=pathlib.Path)
    parser.add_argument('existing', type=pathlib.Path)
    parser.add_argument('output', type=pathlib.Path)
    parser.add_argument('--include-missing', action='store_true', help='Include every pack turn in a new audio release')
    parser.add_argument('--language', required=True, help='XTTS language code')
    parser.add_argument('--url', default='http://127.0.0.1:8020')
    args = parser.parse_args()
    source = json.loads((args.existing / 'manifest.json').read_text())
    pack = json.loads(args.pack.read_text())
    assignments = {}
    for index, lesson in enumerate(pack['lessons']):
        cast = {}
        for turn in lesson['turns']:
            assignments[lesson['id'], turn['id']] = (turn, voice_for(turn['speaker'], cast, index))
    if args.include_missing:
        present = {(clip['lesson'], clip['turn']) for clip in source['clips']}
        for lesson in pack['lessons']:
            for turn in lesson['turns']:
                if (lesson['id'], turn['id']) not in present:
                    source['clips'].append(dict(
                        lesson=lesson['id'], turn=turn['id'], speaker=turn['speaker'],
                        unit=lesson['unitId'], voice=None,
                        file=f"{lesson['unitId']}/{lesson['id']}.{turn['id']}.mp3"))
    args.output.mkdir(parents=True, exist_ok=True)
    checkpoint = args.output / 'progress.json'
    done = json.loads(checkpoint.read_text()) if checkpoint.exists() else {}
    clips = []
    for index, original in enumerate(source['clips']):
        turn, voice = assignments[original['lesson'], original['turn']]
        identity = digest(json.dumps([turn['french'], voice, 0, args.language], ensure_ascii=False).encode())
        key = original["lesson"] + "/" + original["turn"] + "/" + identity
        old = done.get(key) or done.get(identity)
        if old and (old["lesson"], old["turn"]) != (original["lesson"], original["turn"]):
            old = None
        if old and (args.output / old['file']).exists():
            data = (args.output / old['file']).read_bytes()
            if len(data) == old['bytes'] and digest(data) == old['sha256']:
                clips.append(old)
                continue
        clip = dict(original)
        if original['voice'] == voice:
            data = (args.existing / original['file']).read_bytes()
            assert len(data) == original['bytes'] and digest(data) == original['sha256']
        else:
            response = post(args.url, dict(text=turn['french'], speaker=voice, rate_percent=0, language=args.language))
            data = base64.b64decode(response['audio_b64'], validate=True)
            assert data, 'empty synthesis'
            clip['file'] = str(pathlib.PurePosixPath(original['file']).with_name(
                pathlib.PurePosixPath(original['file']).stem + '.' + identity[:12] + '.mp3'))
            sentences = response.get('sentences', [])
            clip['durationMs'] = round(sentences[-1]['offset_ms'] + sentences[-1]['duration_ms']) if sentences else 0
        clip.update(voice=voice, bytes=len(data), sha256=digest(data))
        target = args.output / clip['file']
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        done[key] = clip
        temp = checkpoint.with_suffix('.tmp')
        temp.write_text(json.dumps(done, ensure_ascii=False, indent=2))
        temp.replace(checkpoint)
        clips.append(clip)
        print(f'{index+1}/{len(source["clips"])} {clip["lesson"]} {voice}', flush=True)
    manifest = dict(source, clips=clips)
    (args.output / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print('COMPLETE', len(clips), 'clips', sum(c['bytes'] for c in clips), 'bytes', flush=True)


if __name__ == '__main__':
    main()
