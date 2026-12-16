import importlib.util
from pathlib import Path
import tempfile
from unittest.mock import patch
import unittest
from types import SimpleNamespace

spec=importlib.util.spec_from_file_location('vector_runner',Path(__file__).resolve().parents[1]/'run_q1_vector_acceptance.py')
module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)


class VectorRunnerGuardTest(unittest.TestCase):
    def test_failed_start_does_not_remove_arbitrary_containers(self):
        calls=[]
        def run(args,**kwargs):
            calls.append(args);return SimpleNamespace(returncode=1,stdout='')
        with tempfile.TemporaryDirectory() as tmp,patch.object(module,'ROOT',Path(tmp)),patch.object(module.subprocess,'run',side_effect=run):
            with self.assertRaises(RuntimeError):module.main()
        self.assertEqual(len(calls),1)
        self.assertEqual(calls[0][:3],['docker','run','-d'])
        self.assertTrue(calls[0][calls[0].index('--name')+1].startswith('q1-vector-test-'))
        self.assertIn(module.IMAGE,calls[0])

    def test_label_mismatch_prevents_removal_and_reports_cleanup_failure(self):
        calls=[]
        def run(args,**kwargs):
            calls.append(args)
            if args[:2]==['docker','run']:return SimpleNamespace(returncode=0,stdout='owned')
            if args[:2]==['docker','port']:return SimpleNamespace(returncode=0,stdout='bad')
            return SimpleNamespace(returncode=0,stdout='foreign-run')
        with tempfile.TemporaryDirectory() as tmp,patch.object(module,'ROOT',Path(tmp)),patch.object(module.subprocess,'run',side_effect=run):
            with self.assertRaisesRegex(RuntimeError,'cleanup failed'):module.main()
        self.assertFalse(any('rm' in c for c in calls))
