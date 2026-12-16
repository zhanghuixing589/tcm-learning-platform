from pathlib import Path
import importlib.util
import os
import tempfile
import unittest


class ProbeCliTests(unittest.TestCase):
    def module(self):
        p=Path(__file__).resolve().parents[1]/'probe_qa.py'
        self.assertTrue(p.exists(),'Probe CLI not implemented')
        spec=importlib.util.spec_from_file_location('probe_cli',p);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m

    def test_env_file_is_allowlisted_and_existing_process_value_wins(self):
        m=self.module()
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'qa.env';p.write_text('AI_MODEL_NAME=file-model\nAI_EMBEDDING_MODEL=embed\nPATH=evil\nAI_INTERNAL_TOKEN=evil\n')
            result=m.load_environment(p,{'AI_MODEL_NAME':'process-model'})
            self.assertEqual(result['AI_MODEL_NAME'],'process-model')
            self.assertEqual(result['AI_EMBEDDING_MODEL'],'embed')
            self.assertNotIn('PATH',result);self.assertNotIn('AI_INTERNAL_TOKEN',result)

    def test_secret_values_are_never_in_configuration_summary(self):
        m=self.module()
        summary=m.config_summary({'AI_MODEL_API_KEY':'private','AI_NEO4J_PASSWORD':'private','AI_EMBEDDING_DIMENSIONS':'3'})
        self.assertNotIn('private',str(summary))
        self.assertEqual(summary['AI_MODEL_API_KEY'],'configured')


if __name__=='__main__':unittest.main()
