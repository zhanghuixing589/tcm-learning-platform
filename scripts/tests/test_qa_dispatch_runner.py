import importlib.util
from pathlib import Path
from types import SimpleNamespace
import tempfile
import unittest
from unittest.mock import patch,MagicMock

SPEC=importlib.util.spec_from_file_location('q1_runner',Path(__file__).resolve().parents[1]/'run_q1_dispatch_acceptance.py')
runner=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(runner)


class DispatchRunnerTest(unittest.TestCase):
    def test_foreign_project_is_rejected_before_credentials_or_process_use(self):
        with tempfile.TemporaryDirectory() as temp:
            fixture=MagicMock();fixture.project='tcm-learning-platform';fixture.doCleanups.return_value=True
            with patch.object(runner,'ROOT',Path(temp)),patch.object(runner,'RealRedisInfrastructureTest',return_value=fixture),patch.object(runner.subprocess,'run') as process:
                with self.assertRaises(ValueError):runner.run('*')
                process.assert_not_called();fixture.doCleanups.assert_called_once()

    def test_java_failure_still_cleans_fixture_and_keeps_credentials_out_of_argv(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);fixture=MagicMock();fixture.project='tcm-q1-redis-test-012345abcdef';fixture.directory=root/'runtime'/fixture.project
            (fixture.directory/'acl').mkdir(parents=True)
            for role in ('cache','streams'):(fixture.directory/('acl/'+role+'.acl')).write_text('user index_probe +config|get',encoding='utf-8')
            fixture.compose=fixture.directory/'compose.json';fixture.values={'AI_INDEX_NAMESPACE':fixture.project,'INDEX_REDIS_STREAMS_PASSWORD':'synthetic-local-secret'}
            fixture.command.return_value=SimpleNamespace(returncode=0,stdout='127.0.0.1:12345');fixture.doCleanups.return_value=True
            with patch.object(runner,'ROOT',root),patch.object(runner,'RealRedisInfrastructureTest',return_value=fixture),patch.object(runner.module,'redis_command',return_value='PONG'),patch.object(runner.subprocess,'run',return_value=SimpleNamespace(returncode=1)) as process:
                self.assertEqual(runner.run('*'),1);fixture.doCleanups.assert_called_once()
                self.assertNotIn('synthetic-local-secret',' '.join(process.call_args.args[0]))
                self.assertEqual(process.call_args.kwargs['env']['TCM_Q1_REDIS_PROJECT'],fixture.project)


if __name__=='__main__':unittest.main()
