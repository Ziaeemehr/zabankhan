import json
import sys
import tempfile
import os
import shutil
import subprocess
import unittest
from unittest.mock import patch
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import improve_persian_pack as pack


class PackTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.src = self.root / "source"
        self.src.mkdir()
        self.entries = [[1,"alpha","noun",1,"","",None,[["first","",[],[],[["example","en","fa"]]],["second","قديم",[],[],[]]],{},[],[]],
                        [2,"alpha","verb",1,"","",None,[["act","قديم",[],[],[]]],{},[],[]],
                        [3,"beta","noun",4,"","",None,[["other","",[],[],[]]],{},[],[]]]
        pack.dump(self.src/"a_.json", {"entries":self.entries})
        pack.dump(self.src/"index.json", {"lang":"fr","format":2,"version":5,"entries":3,"persian":2,"shards":["a_"]})

    def tearDown(self): self.tmp.cleanup()

    def test_selects_words_and_keeps_all_pos(self):
        # Frequency bands run in the opposite direction to the stable rank ID.
        self.entries[0][3]=self.entries[1][3]=5
        self.entries[2][3]=1
        pack.dump(self.src/"a_.json", {"entries":self.entries})
        chosen=pack.select_entries(pack.load_pack(self.src),1)
        self.assertEqual([x[2][1:3] for x in chosen], [["alpha","noun"],["alpha","verb"]])
        next_words=pack.select_entries(pack.load_pack(self.src),2,1)
        self.assertEqual({x[2][1] for x in next_words},{"beta"})

    def test_ids_reject_duplicate_missing_extra_and_malformed_persian(self):
        good={"id":"a_.json:0:0","fa":"گرفتن","en_short":"take","confidence":"high"}
        self.assertEqual(set(pack.validate_items([good],{"a_.json:0:0"},"gen")),{"a_.json:0:0"})
        for items, expected in [([good,good],{"a_.json:0:0"}),([], {"a_.json:0:0"}),([dict(good,id="a_:0:1")],{"a_.json:0:0"})]:
            with self.assertRaises(ValueError): pack.validate_items(items,expected,"gen")
        self.assertFalse(pack.gen.valid_fa("take گرفتن"))

    def test_merge_replaces_only_approved_sense_and_blocks_mutation_or_incomplete(self):
        out=self.root/"out"; pack.prepare(self.src,out)
        for n in range(3):
            work=out/f"worker-{n}"; inputs=json.loads((work/"inputs.json").read_text())
            g={x["id"]:{"id":x["id"],"fa":"جدید","en_short":None,"confidence":"high" if x["id"]=="a_.json:0:0" else "low"} for x in inputs}
            j={x["id"]:{"id":x["id"],"verdict":"ok"} for x in inputs if g[x["id"]]["confidence"]=="high"}
            pack.dump(work/"complete.json",{"hashes":json.loads((out/"manifest.json").read_text())["hashes"],"approved":["a_.json:0:0"] if n==0 else [],"generated":g,"judged":j})
        pack.merge(out)
        staged=json.loads((out/"pack/a_.json").read_text())["entries"]
        self.assertEqual(staged[0][7][0][1],"جدید")
        self.assertEqual(staged[0][7][1][1],"قديم")
        self.assertEqual(staged[0][8:],self.entries[0][8:])
        expected=json.loads(json.dumps(self.entries)); expected[0][7][0][1]="جدید"
        self.assertEqual(staged,expected)
        index=json.loads((out/"pack/index.json").read_text())
        self.assertEqual(index["persian"],3)  # The pack builder counts translated senses.
        out_incomplete=self.root/"incomplete"; pack.prepare(self.src,out_incomplete)
        with self.assertRaises(ValueError): pack.merge(out_incomplete)
        out2=self.root/"out2"; pack.prepare(self.src,out2)
        (self.src/"a_.json").write_text("{}",encoding="utf-8")
        with self.assertRaises(ValueError): pack.merge(out2)

    def test_exactly_500_words_with_every_pos(self):
        rows=[("a_.json",i,[i,str(i//2),"noun" if i%2 else "verb",5]) for i in range(1200)]
        chosen=pack.select_entries(rows)
        self.assertEqual(len(chosen),1000)
        self.assertEqual(len({e[1] for _,_,e in chosen}),500)

    def test_load_uses_forward_manifest_and_rejects_unsafe_keys(self):
        pack.dump(self.src/"reverse-fa-0627.json",[["آب",1]])
        self.assertEqual(len(pack.load_pack(self.src)),3)
        idx=json.loads((self.src/"index.json").read_text()); idx["shards"]=["../escape"]
        pack.dump(self.src/"index.json",idx)
        with self.assertRaises(ValueError): pack.load_pack(self.src)

    def test_worker_generation_judge_resume_and_merge(self):
        out=self.root/"run"; pack.prepare(self.src,out)
        pack.prepare(self.src,out)  # Restart the Bash coordinator without discarding checkpoints.
        def fake(prompt,schema,usage):
            items=[json.loads(line) for line in prompt.splitlines() if line.startswith('{')]
            if schema==pack.gen.SCHEMA:
                return {"items":[{"id":x["id"],"fa":"جدید","en_short":None,"confidence":"high"} for x in items]}
            return {"items":[{"id":x["id"],"verdict":"ok"} for x in items]}
        with patch.object(pack.gen,"ask_codex",side_effect=fake):
            for n in range(3): pack.worker(out,n)
        with patch.object(pack.gen,"ask_codex",side_effect=AssertionError("checkpoint not reused")):
            for n in range(3): pack.worker(out,n)
        pack.merge(out)
        report=json.loads((out/"report.json").read_text())
        self.assertEqual((report["passed"],report["changed"],report["entries"]),(4,4,3))
        # Source index changes also invalidate a run.
        idx=json.loads((self.src/"index.json").read_text()); idx["version"]+=1
        pack.dump(self.src/"index.json",idx)
        with self.assertRaises(ValueError): pack.merge(out)

    def test_bash_waits_all_workers_and_never_merges_on_failure(self):
        scripts=self.root/"scripts"; scripts.mkdir()
        shutil.copyfile(Path(pack.__file__).with_name("run_persian_pack.sh"),scripts/"run.sh")
        fake=scripts/"python3"
        fake.write_text('''#!/bin/bash
command=$2
if [[ $command == prepare ]]; then mkdir -p "$4"; exit 0; fi
if [[ $command == worker ]]; then
  if [[ $4 == 0 ]]; then exit 1; fi
  sleep 0.1
  touch "$3/done-$4"
  exit 0
fi
touch "$3/merged"
''')
        fake.chmod(0o755)
        out=self.root/"bash-out"
        result=subprocess.run(["bash",str(scripts/"run.sh"),str(self.src),str(out),"0","1"],
                              env={**os.environ,"PATH":str(scripts)+os.pathsep+os.environ["PATH"]},capture_output=True)
        self.assertNotEqual(result.returncode,0)
        self.assertTrue((out/"done-1").exists() and (out/"done-2").exists())
        self.assertFalse((out/"merged").exists())

    def test_incomplete_model_response_retries_before_checkpointing(self):
        good={"id":"a_.json:0:0","fa":"گرفتن","en_short":None,"confidence":"high"}
        with patch.object(pack.gen,"ask_codex",side_effect=[{"items":[]},{"items":[good]}]) as ask, patch.object(pack.time,"sleep"):
            result=pack.ask_validated("prompt",pack.gen.SCHEMA,{good["id"]},"gen",str(self.root/"usage.jsonl"))
        self.assertEqual(result,{good["id"]:good})
        self.assertEqual(ask.call_count,2)

    def test_only_high_confidence_valid_persian_with_ok_can_replace(self):
        out=self.root/"gates"; pack.prepare(self.src,out)
        def fake(prompt,schema,usage):
            items=[json.loads(line) for line in prompt.splitlines() if line.startswith('{')]
            if schema==pack.gen.SCHEMA:
                return {"items":[{"id":x["id"],"fa":"take گرفتن" if x["en"]=="other" else "جدید",
                                  "en_short":None,"confidence":"low" if x["en"]=="act" else "high"} for x in items]}
            return {"items":[{"id":x["id"],"verdict":"ok" if x["en"]=="first" else "acceptable"} for x in items]}
        with patch.object(pack.gen,"ask_codex",side_effect=fake):
            for n in range(3): pack.worker(out,n)
        pack.merge(out)
        staged=json.loads((out/"pack/a_.json").read_text())["entries"]
        expected=json.loads(json.dumps(self.entries)); expected[0][7][0][1]="جدید"
        self.assertEqual(staged,expected)
        self.assertEqual(json.loads((out/"report.json").read_text())["passed"],1)


if __name__=="__main__": unittest.main()
