import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

SPEC=importlib.util.spec_from_file_location('migration_runner',Path(__file__).resolve().parents[1]/'run_q1_migration_acceptance.py')
runner=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(runner)


class MigrationRunnerGuardTest(unittest.TestCase):
    def test_only_explicit_migration_methods_can_run(self):
        value='cn.tcm.platform.qa.IndexExecutionMigrationTest#upgradePreservesEveryOldColumnAndRowAndChecksLedgerConstraints'
        self.assertEqual(runner.validate_pattern(value),value)
        for bad in ['*','cn.tcm.platform.IdentityIntegrationTest#login','CommunityMigrationTest','']:
            with self.assertRaises(ValueError):runner.validate_pattern(bad)

    def test_fixture_cannot_target_main_project_or_escape_runtime(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);project='tcm-q1-mysql-test-012345abcdef'
            with patch.object(runner,'ROOT',root):
                runner.validate_fixture(root/'runtime/q1-batch-two'/project,project)
                for path,name in [(root/'elsewhere'/project,project),(root/'runtime/q1-batch-two/tcm-learning-platform','tcm-learning-platform')]:
                    with self.assertRaises(ValueError):runner.validate_fixture(path,name)

    def test_explicit_batch_output_preserves_previous_batch_pointer(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);project='tcm-q1-mysql-test-012345abcdef'
            with patch.object(runner,'ROOT',root):
                current=root/'runtime/q1-batch-three'
                self.assertEqual(runner.report_root(current),current)
                runner.validate_fixture(current/project,project,current)
                with self.assertRaises(ValueError):runner.validate_fixture(root/'runtime/q1-batch-two'/project,project,current)

    def test_output_cannot_escape_or_select_runtime_credentials(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp)
            with patch.object(runner,'ROOT',root):
                for bad in [root/'runtime/qa.env',root/'runtime/q1-batch-three/child',root/'outside/q1-batch-three']:
                    with self.assertRaises(ValueError):runner.report_root(bad)

    def test_readiness_budget_is_bounded(self):
        self.assertEqual(runner.readiness_budget(300),300)
        for bad in [True,0,29,601,10**9,'300']:
            with self.assertRaises(ValueError):runner.readiness_budget(bad)


if __name__=='__main__':unittest.main()
