from pathlib import Path
import sys
import unittest
import json
import os
import uuid
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from role_permission_cutover import target_roles, validate_plan, seal, inventory, mutate


class CutoverPlanTest(unittest.TestCase):
    def test_legacy_is_operator_without_inventing_qualification(self):
        self.assertEqual(target_roles({'roles':['LEARNER','REVIEWER'],'qualified':False}), ['CONTENT_OPERATOR','LEARNER','REVIEWER'])
        self.assertNotIn('PROFESSIONAL_REVIEWER', target_roles({'roles':['ADMIN'],'qualified':True}))

    def test_only_existing_professional_scope_and_identity_can_map_professional(self):
        self.assertIn('PROFESSIONAL_REVIEWER',target_roles({'roles':['REVIEWER'],'qualified':True}))
        self.assertNotIn('PROFESSIONAL_REVIEWER',target_roles({'roles':['REVIEWER'],'qualified':False}))

    def test_tampered_or_expanded_plan_is_rejected(self):
        p={'version':1,'batch':'p6-'+'a'*32,'schema':'tcm_stage_one','accounts':[{'id':1,'roles':['LEARNER'],'qualified':False,'target':['LEARNER']}],'sources':[{'id':2,'use':'SOURCE'}]}
        p=seal(p);validate_plan(p)
        p['accounts'][0]['target'].append('ADMIN')
        with self.assertRaises(ValueError):validate_plan(p)
        p=seal(p)
        with self.assertRaises(ValueError):validate_plan(p)


@unittest.skipUnless(os.environ.get('P6_MYSQL_TESTS')=='1','Opt-in owned MySQL schema')
class CutoverMySqlTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        from dev_mysql import sql
        root=Path(__file__).resolve().parents[2]
        state=json.loads((root/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
        if (root/'runtime').resolve() not in Path(state['scratch']).resolve().parents:raise ValueError('Not checkout owned')
        cls.schema='p6_cutover_'+uuid.uuid4().hex
        cls.raw=staticmethod(lambda statement:sql(Path('D:/develop/mysql8.0/bin'),state,statement))
        cls.query=staticmethod(lambda statement:cls.raw('USE `'+cls.schema+"`; SET time_zone='+00:00'; SET SESSION group_concat_max_len=16777216;"+statement))
        try:
            cls.raw('CREATE DATABASE `'+cls.schema+'` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;')
            tables=['sys_users','sys_user_roles','sys_roles','sys_permissions','sys_role_permissions','professional_domains','professional_authorizations','sys_audit_logs','source_documents']
            cls.query(';'.join('CREATE TABLE '+t+' LIKE tcm_stage_one.'+t for t in tables)+';')
            cls.query("CREATE TABLE flyway_schema_history(version VARCHAR(20),success BOOLEAN); INSERT INTO flyway_schema_history VALUES('26',1); INSERT INTO sys_roles SELECT * FROM tcm_stage_one.sys_roles; INSERT INTO sys_permissions SELECT * FROM tcm_stage_one.sys_permissions; INSERT INTO sys_role_permissions SELECT * FROM tcm_stage_one.sys_role_permissions; DELETE rp FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='REVIEWER';")
        except Exception:
            cls.tearDownClass();raise

    @classmethod
    def tearDownClass(cls):
        import re
        if re.fullmatch('p6_cutover_[a-f0-9]{32}',cls.schema):cls.raw('DROP DATABASE `'+cls.schema+'`;')

    def setUp(self):
        self.query("DELETE FROM sys_audit_logs; DELETE FROM sys_user_roles; DELETE FROM sys_users; INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900001,'p6_tool_admin','unchanged','Synthetic'),(900002,'p6_tool_legacy','unchanged','Synthetic'); INSERT INTO sys_user_roles(user_id,role_id) SELECT 900001,id FROM sys_roles WHERE code IN ('LEARNER','ADMIN'); INSERT INTO sys_user_roles(user_id,role_id) SELECT 900002,id FROM sys_roles WHERE code IN ('LEARNER','REVIEWER');")

    def plan(self):
        accounts,sources=inventory(self.query)
        return seal({'version':1,'batch':'p6-'+uuid.uuid4().hex,'schema':'tcm_stage_one','accounts':accounts,'sources':sources})

    def test_apply_repeat_rollback_preserve_credentials_and_audit(self):
        plan=self.plan()
        self.assertEqual(mutate(self.query,plan,900001)['changed'],1)
        self.assertTrue(mutate(self.query,plan,900001)['repeated'])
        other=seal(dict(plan,extra='different reviewed document'))
        with self.assertRaises(ValueError):mutate(self.query,other,900001)
        accounts,_=inventory(self.query);self.assertIn('CONTENT_OPERATOR',accounts[1]['roles'])
        self.assertNotIn('PROFESSIONAL_REVIEWER',accounts[1]['roles'])
        self.assertEqual(mutate(self.query,plan,900001,True)['changed'],1)
        self.assertTrue(mutate(self.query,plan,900001,True)['repeated'])
        accounts,_=inventory(self.query);self.assertEqual(accounts[1]['roles'],['LEARNER','REVIEWER'])
        self.assertEqual(self.query('SELECT password_hash FROM sys_users WHERE id=900002;'),'unchanged')
        self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'4')
        with self.assertRaises(ValueError):mutate(self.query,plan,900001)

    def test_stale_plan_and_later_revocation_refuse_without_partial_writes(self):
        plan=self.plan()
        self.query("UPDATE sys_users SET status='DISABLED' WHERE id=900002;")
        with self.assertRaises(RuntimeError):mutate(self.query,plan,900001)
        self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'0')
        self.query("UPDATE sys_users SET status='ACTIVE' WHERE id=900002;")
        plan=self.plan();mutate(self.query,plan,900001)
        self.query("DELETE ur FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=900002 AND r.code='CONTENT_OPERATOR';")
        with self.assertRaises(RuntimeError):mutate(self.query,plan,900001,True)
        self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'2')
        self.assertEqual(mutate(self.query,plan,900001)['changed'],0)

    def test_late_conflict_rolls_back_earlier_account_and_disabled_actor_is_refused(self):
        self.query("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900003,'p6_tool_second','unchanged','Synthetic'); INSERT INTO sys_user_roles(user_id,role_id) SELECT 900003,id FROM sys_roles WHERE code IN ('LEARNER','REVIEWER');")
        plan=self.plan();self.query("UPDATE sys_users SET status='DISABLED' WHERE id=900003;")
        with self.assertRaises(RuntimeError):mutate(self.query,plan,900001)
        self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'0')
        self.assertNotIn('CONTENT_OPERATOR',inventory(self.query)[0][1]['roles'])
        self.query("UPDATE sys_users SET status='DISABLED' WHERE id=900001;")
        with self.assertRaises(RuntimeError):mutate(self.query,self.plan(),900001)
        self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'0')

    def test_existing_professional_scope_is_preserved_and_changed_scope_blocks_rollback(self):
        self.query("INSERT INTO professional_domains(id,code,name,keywords) VALUES(900001,'p6-tool-domain','P6 tool domain',JSON_ARRAY()); INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by) VALUES(900002,900001,'SOURCE_ADMISSION',UTC_TIMESTAMP()-INTERVAL 1 HOUR,UTC_TIMESTAMP()+INTERVAL 1 HOUR,'ACTIVE','Synthetic existing evidence',900001);")
        try:
            plan=self.plan();self.assertTrue(plan['accounts'][1]['qualified'])
            mutate(self.query,plan,900001)
            self.assertIn('PROFESSIONAL_REVIEWER',inventory(self.query)[0][1]['roles'])
            self.assertEqual(self.query('SELECT COUNT(*) FROM professional_authorizations;'),'1')
            self.query("UPDATE professional_authorizations SET status='REVOKED',lock_version=lock_version+1;")
            with self.assertRaises(RuntimeError):mutate(self.query,plan,900001,True)
            self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'2')
        finally:
            self.query('DELETE FROM professional_authorizations; DELETE FROM professional_domains;')

    def test_missing_target_dictionary_is_not_reported_as_success(self):
        plan=self.plan();self.query("UPDATE sys_roles SET code='MISSING_OPERATOR' WHERE code='CONTENT_OPERATOR';")
        try:
            with self.assertRaises(RuntimeError):mutate(self.query,plan,900001)
            self.assertEqual(self.query('SELECT COUNT(*) FROM sys_audit_logs;'),'0')
        finally:self.query("UPDATE sys_roles SET code='CONTENT_OPERATOR' WHERE code='MISSING_OPERATOR';")


if __name__=='__main__':unittest.main()
