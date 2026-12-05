from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from generate_p6_verification import account_proposal, source_proposal, render_account

class VerificationDraftTest(unittest.TestCase):
    def test_old_reviewer_is_not_an_authorized_professional_mapping(self):
        row={'id':7,'status':'ACTIVE','roles':'REVIEWER','article':0,'source':8,'knowledge':2,'science':0,'grants':0,'validGrants':0}
        proposal=account_proposal(row)
        self.assertIsNone(proposal['approvedRoles']);self.assertIsNone(proposal['professionalScope'])
        self.assertEqual(proposal['status'],'REQUIRES_DUTY_VERIFICATION')
        self.assertIn('资质',proposal['candidate'])
    def test_source_file_type_and_shared_file_do_not_authorize_new_uses(self):
        proposal=source_proposal({'type':'BOOK','scienceIds':'8,9','rag':1,'reviewState':'APPROVED'})
        self.assertIsNone(proposal['approvedUses']);self.assertFalse(proposal['grantPublication']);self.assertFalse(proposal['grantRag'])
    def test_account_render_never_includes_private_profile_or_material(self):
        row={'id':7,'status':'ACTIVE','roles':'LEARNER','article':0,'source':0,'knowledge':0,'science':0,'grants':0,'validGrants':0,'username':'PRIVATE_USER_SENTINEL','password_hash':'PRIVATE_HASH_SENTINEL','evidence':'PRIVATE_EVIDENCE_SENTINEL'}
        text=render_account(row)
        self.assertNotIn('SENTINEL',text);self.assertIn('U-7',text)

if __name__=='__main__':unittest.main()
