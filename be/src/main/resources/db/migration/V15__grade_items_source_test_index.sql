-- Exported test columns are looked up by source test (one column per class and test; regrade notice)
CREATE INDEX ix_grade_items_source_test
  ON grading.grade_items (source_test_id, class_id)
  WHERE source_test_id IS NOT NULL AND deleted_at IS NULL;
