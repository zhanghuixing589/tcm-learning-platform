import unittest
from unittest.mock import patch
from pathlib import Path
import importlib.util

spec=importlib.util.spec_from_file_location('q1runner',Path(__file__).parents[1]/'run_q1_pipeline.py')
runner=importlib.util.module_from_spec(spec)
spec.loader.exec_module(runner)


class PipelineGuard(unittest.TestCase):
    def test_failed_start_has_no_delete(self):
        with patch.object(runner,'docker',side_effect=RuntimeError('start')) as docker:
            with self.assertRaises(RuntimeError), runner.container('a','graph',runner.NEO,7687,{}):
                self.fail('unreachable')
            self.assertEqual(docker.call_count,1)

    def test_wrong_label_has_no_delete(self):
        with patch.object(runner,'docker',side_effect=['owned','127.0.0.1:1234','foreign']) as docker:
            with self.assertRaisesRegex(RuntimeError,'Ownership'), runner.container('a','graph',runner.NEO,7687,{}) as port:
                self.assertEqual(port,'1234')
            self.assertEqual(docker.call_count,3)

    def test_error_removes_only_owned_anonymous_volumes(self):
        with patch.object(runner,'docker',side_effect=['owned','127.0.0.1:1234','mine','ok']) as docker:
            with self.assertRaisesRegex(RuntimeError,'simulated'), runner.container('mine','graph',runner.NEO,7687,{}):
                raise RuntimeError('simulated')
            docker.assert_called_with('rm','-f','-v','owned')
