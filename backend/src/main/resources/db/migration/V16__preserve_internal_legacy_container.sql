-- The hidden article draft container has a strict identity checked by the article workflow.
-- It is already inactive and never appears in navigation; it is not a user-facing section.
UPDATE community_sections
SET lifecycle='FORMAL',lock_version=lock_version+1
WHERE BINARY code='legacy-content' AND BINARY name='历史内容' AND BINARY normalized_name='历史内容'
  AND parent_id IS NULL AND owner_id IS NULL AND created_by IS NULL
  AND active=0 AND lifecycle='ARCHIVED';
