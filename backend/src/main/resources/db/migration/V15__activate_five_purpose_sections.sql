-- Retire the old navigation without deleting historical content, revisions or memberships.
UPDATE community_sections
SET active=0,lifecycle='ARCHIVED',lock_version=lock_version+1
WHERE section_kind='LEGACY' AND (active<>0 OR lifecycle<>'ARCHIVED');
