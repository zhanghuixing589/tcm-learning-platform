import importlib.util
from pathlib import Path
import tempfile
import unittest
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

MODULE = Path(__file__).resolve().parents[1] / 'qa_isolation.py'


class IsolationPolicyTests(unittest.TestCase):
    def policy(self):
        self.assertTrue(MODULE.exists(), 'isolated runner is not implemented')
        spec = importlib.util.spec_from_file_location('qa_isolation', MODULE)
        mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(mod)
        return mod

    def test_rejects_foreign_data_directory_and_unsafe_schema(self):
        m = self.policy()
        with tempfile.TemporaryDirectory() as d:
            root = Path(d) / 'runtime'; root.mkdir()
            with self.assertRaises(ValueError):
                m.validate_state(root, {'scratch': d, 'port': 3306})
            for value in ['tcm_stage_one', 'qa_q0_abc', 'qa_q0_' + 'a'*32 + ';DROP']:
                with self.assertRaises(ValueError): m.owned_schema(value)

    def test_child_environment_cannot_inherit_spring_json_override(self):
        m = self.policy()
        with self.assertRaises(ValueError):
            m.child_environment({'SPRING_APPLICATION_JSON': '{"spring":{}}'}, 12345, 'qa_q0_'+'a'*32, 'qa_test', 'secret')

    def test_snapshot_counts_and_missing_rows(self):
        from unittest.mock import Mock, patch
        m = self.policy()
        with patch.object(m.secrets, 'token_hex', return_value='marker'):
            m.sql = Mock(side_effect=['a\nb','marker2marker\n2\n1\nmarker0marker'])
            good = m.main_fingerprint(None, {})
            self.assertEqual(len(good),64)
            self.assertIn('CONSISTENT SNAPSHOT, READ ONLY',m.sql.call_args.args[2])
            for partial in ('', 'marker2marker\n1', 'marker2marker\n2\n1\nmarker1marker'):
                m.sql = Mock(side_effect=['a\nb',partial])
                with self.assertRaises(RuntimeError):
                    m.main_fingerprint(None, {})

    def test_uncertain_drop_needs_exact_absence(self):
        from unittest.mock import Mock
        m = self.policy()
        name = 'qa_q0_' + 'a' * 32
        m.sql = Mock(side_effect=['0', '1', '', TimeoutError()])
        self.assertTrue(m.schema_absent(None, {}, name))
        for _ in range(3):
            self.assertFalse(m.schema_absent(None, {}, name))
        with self.assertRaises(ValueError):
            m.schema_absent(None, {}, 'tcm_stage_one')

    def test_binary_snapshot_is_lossless_and_text_queries_stay_strict(self):
        from unittest.mock import patch
        m = self.policy()
        binary = Path('mysql-bin')
        state = {'memory': 'fixture'}
        blob = b'\x89\xff\x00\xc0\r\n\t'

        def mysql(command, *, input, **kwargs):
            if b'information_schema.tables' in input:
                self.assertNotIn('--binary-as-hex', command)
                output = b'attachments\r\n'
            elif b'CONSISTENT SNAPSHOT' in input:
                field = b'0x' + blob.hex().upper().encode() if '--binary-as-hex' in command else blob
                output = b'marker1marker\r\n1\t' + field + '\t中文\u2028正文\r\n'.encode()
            else:
                self.assertNotIn('--binary-as-hex', command)
                output = blob
            return m.subprocess.CompletedProcess(command, 0, stdout=output)

        with patch.object(m.subprocess, 'run', side_effect=mysql), patch.object(m.secrets, 'token_hex', return_value='marker'):
            with self.assertRaises(UnicodeDecodeError):
                m.sql(binary, state, 'SELECT binary_fixture')
            original = m.main_fingerprint(binary, state)
            self.assertEqual(original, m.main_fingerprint(binary, state))
            blob = b'\x89\xfe\x00\xc0\r\n\t'
            self.assertNotEqual(original, m.main_fingerprint(binary, state))

    def test_batch_fingerprint_sorts_rows_without_splitting_unicode_text(self):
        from unittest.mock import Mock, patch
        m = self.policy()

        def digest(body):
            m.sql = Mock(side_effect=['a', 'marker2marker\r\n' + body])
            return m.main_fingerprint(None, {})

        with patch.object(m.secrets, 'token_hex', return_value='marker'):
            first = digest('z\u2028a\r\nb')
            self.assertEqual(first, digest('b\nz\u2028a'))
            self.assertNotEqual(first, digest('z\r\nb\u2028a'))

    def test_child_uses_restricted_identity_and_explicit_schema(self):
        m = self.policy()
        env = m.child_environment({}, 12345, 'qa_q0_'+'b'*32, 'qa_test', 'secret')
        self.assertIn('/qa_q0_'+'b'*32+'?', env['SPRING_DATASOURCE_URL'])
        self.assertEqual(env['SPRING_DATASOURCE_USERNAME'], 'qa_test')
        self.assertEqual(env['SPRING_DATASOURCE_PASSWORD'], 'secret')
        self.assertEqual(env['TCM_QA_TEST_SCHEMA'], 'qa_q0_'+'b'*32)

    def test_java_database_overrides_cannot_bypass_isolation(self):
        m=self.policy()
        with self.assertRaises(ValueError):
            m.child_environment({'JAVA_TOOL_OPTIONS':'-Dspring.datasource.username=root'},12345,'qa_q0_'+'c'*32,'qa_test','secret')

    def test_flyway_cannot_inherit_a_separate_main_database_connection(self):
        m=self.policy()
        with self.assertRaises(ValueError):m.child_environment({'SPRING_FLYWAY_URL':'jdbc:mysql://127.0.0.1/main','SPRING_FLYWAY_USER':'root'},12345,'qa_q0_'+'c'*32,'qa_test','secret')
        env=m.child_environment({},12345,'qa_q0_'+'c'*32,'qa_test','secret')
        # Existing tests intentionally use their own DynamicPropertySource schemas.
        self.assertNotIn('SPRING_FLYWAY_URL',env)

    def test_spring_test_context_cache_is_bounded_without_changing_app_configuration(self):
        m=self.policy()
        env=m.child_environment({'JAVA_TOOL_OPTIONS':'-Xmx512m'},12345,'qa_q0_'+'d'*32,'qa_test','secret')
        self.assertIn('-Xmx512m',env['JAVA_TOOL_OPTIONS'])
        self.assertIn('-Dspring.test.context.cache.maxSize=4',env['JAVA_TOOL_OPTIONS'])


if __name__ == '__main__': unittest.main()
