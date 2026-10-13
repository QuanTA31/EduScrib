-- What a student may see: the final score only when it is published AND every component of the class is published
-- (otherwise a hidden component could be computed back from the final score and the published ones)
CREATE OR REPLACE VIEW grading.student_visible_grades_view AS
SELECT cs.student_id, cs.teacher_id, cs.class_id, cs.enrollment_id,
       cs.component_id, cs.component_name, cs.weight_percent, cs.display_order, cs.is_published,
       CASE WHEN cs.is_published THEN round(cs.component_average, 2) END AS component_average,
       CASE WHEN cs.is_published THEN (
         SELECT jsonb_agg(jsonb_build_object('itemName', gi.item_name, 'score', s.score) ORDER BY gi.display_order)
         FROM grading.grade_items gi
         LEFT JOIN grading.grade_item_scores s ON s.grade_item_id = gi.id AND s.enrollment_id = cs.enrollment_id
         WHERE gi.component_id = cs.component_id AND gi.deleted_at IS NULL
       ) END AS item_scores,
       CASE WHEN fg.is_final_grade_published
             AND NOT EXISTS (SELECT 1 FROM grading.grade_components gc
                             WHERE gc.class_id = cs.class_id AND gc.deleted_at IS NULL AND NOT gc.is_published)
            THEN fg.final_score END AS published_final_score
FROM grading.enrollment_grade_component_scores_view cs
JOIN grading.enrollment_final_grades_view fg ON fg.enrollment_id = cs.enrollment_id;

-- Classes whose final grade is published while a component is still hidden: hide the final grade
UPDATE grading.class_grade_settings s
SET is_final_grade_published = FALSE, final_grade_published_at = NULL
WHERE s.is_final_grade_published
  AND EXISTS (SELECT 1 FROM grading.grade_components gc
              WHERE gc.class_id = s.class_id AND gc.deleted_at IS NULL AND NOT gc.is_published);
