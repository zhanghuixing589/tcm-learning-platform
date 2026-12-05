import copy
import hashlib
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from role_permission_audit import table_snapshot, compare_snapshots, evidence_path, save_report


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


class RolePermissionAuditTest(unittest.TestCase):
    def table(self, rows):
        return table_snapshot(['id', 'state'], ['id'], rows)

    def snapshot(self, table):
        return {'formatVersion': 1, 'schema': 'tcm_stage_one', 'tables': {'history': table}}

    def test_row_order_does_not_change_stable_digest(self):
        rows=[(digest('1'), digest('approved')), (digest('2'), digest('pending'))]
        a=self.snapshot(self.table(rows))
        b=self.snapshot(self.table(list(reversed(rows))))
        a['capturedAtUtc']='before'; b['capturedAtUtc']='after'
        self.assertTrue(compare_snapshots(a,b)['equal'])
        self.assertEqual(a['tables'], b['tables'])

    def test_counts_alone_cannot_hide_rewritten_history(self):
        before=self.snapshot(self.table([(digest('1'),digest('approved'))]))
        after=self.snapshot(self.table([(digest('1'),digest('rejected'))]))
        result=compare_snapshots(before,after)
        self.assertFalse(result['equal'])
        self.assertEqual(result['changes']['history']['changed'],1)

    def test_additions_and_deletions_are_reported_separately(self):
        before=self.snapshot(self.table([(digest('old'),digest('v'))]))
        after=self.snapshot(self.table([(digest('new'),digest('v'))]))
        result=compare_snapshots(before,after)
        self.assertEqual(result['changes']['history']['added'],1)
        self.assertEqual(result['changes']['history']['removed'],1)

    def test_duplicate_or_invalid_row_fingerprints_are_rejected(self):
        with self.assertRaises(ValueError):self.table([(digest('1'),digest('v'))]*2)
        with self.assertRaises(ValueError):self.table([('private-id','not-a-hash')])

    def test_lost_table_or_changed_columns_cannot_look_equal(self):
        before=self.snapshot(self.table([])); after=copy.deepcopy(before)
        after['tables']={}
        self.assertFalse(compare_snapshots(before,after)['equal'])
        after=self.snapshot(table_snapshot(['id','other'],['id'],[]))
        self.assertFalse(compare_snapshots(before,after)['equal'])

    def test_corrupt_record_count_is_rejected(self):
        before=self.snapshot(self.table([])); before['tables']['history']['count']=5
        with self.assertRaises(ValueError):compare_snapshots(before,before)

    def test_two_identical_partial_snapshots_cannot_satisfy_required_coverage(self):
        partial=self.snapshot(self.table([]))
        with self.assertRaises(ValueError):compare_snapshots(partial,partial,required_tables=['history','missing'])

    def test_evidence_stays_in_runtime_and_existing_baseline_is_preserved(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            with self.assertRaises(ValueError):evidence_path(root/'docs/private.json',root)
            target=evidence_path(root/'runtime/baseline.json',root)
            save_report(target,{'stable':True})
            with self.assertRaises(FileExistsError):save_report(target,{'stable':False})
            self.assertIn('true',target.read_text(encoding='utf-8'))


if __name__=='__main__':unittest.main()
