-- 初始化脚本：不删除表、不清空数据、不覆盖已有课程和选课记录。
CREATE TABLE IF NOT EXISTS demo7_student (
    student_id VARCHAR(30) PRIMARY KEY,
    name VARCHAR(50) NOT NULL
);
CREATE TABLE IF NOT EXISTS demo7_course (
    course_id VARCHAR(20) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    teacher VARCHAR(50) NOT NULL,
    credits INTEGER NOT NULL CHECK (credits > 0),
    class_time VARCHAR(50) NOT NULL,
    capacity INTEGER NOT NULL CHECK (capacity > 0),
    occupied INTEGER NOT NULL CHECK (occupied >= 0 AND occupied <= capacity)
);
CREATE TABLE IF NOT EXISTS demo7_selection (
    student_id VARCHAR(30) NOT NULL REFERENCES demo7_student(student_id),
    course_id VARCHAR(20) NOT NULL REFERENCES demo7_course(course_id),
    selected_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (student_id, course_id)
);
CREATE INDEX IF NOT EXISTS demo7_selection_course_idx ON demo7_selection(course_id);
-- 兼容已有数据库，原有选课记录会自动获得 ID，原联合主键保持不变。
ALTER TABLE demo7_selection ADD COLUMN IF NOT EXISTS selection_id BIGINT GENERATED ALWAYS AS IDENTITY;
CREATE UNIQUE INDEX IF NOT EXISTS demo7_selection_id_idx ON demo7_selection(selection_id);
COMMENT ON TABLE demo7_selection IS '正式选课记录，联合主键禁止同一学生重复选择同一课程';
COMMENT ON COLUMN demo7_selection.selected_at IS '该条正式选课成功写入数据库的时间';
COMMENT ON COLUMN demo7_course.occupied IS '原系统中其他模拟学生已占用的固定人数';
INSERT INTO demo7_student (student_id, name) VALUES
    ('20260001', '张同学'), ('20260002', '李同学')
    ON CONFLICT (student_id) DO NOTHING;
-- 以下五门课程的字段、排序、初始名额与原 CourseServlet 完全一致。
INSERT INTO demo7_course (course_id, name, teacher, credits, class_time, capacity, occupied) VALUES
    ('CS101', 'Java 程序设计', '陈老师', 3, '周一 1–2 节', 5, 2),
    ('CS102', 'Web 应用开发', '李老师', 3, '周二 3–4 节', 4, 1),
    ('CS103', '数据结构', '王老师', 4, '周三 1–2 节', 3, 1),
    ('CS104', '计算机网络', '赵老师', 3, '周四 5–6 节', 1, 0),
    ('CS105', '软件工程', '刘老师', 2, '周五 3–4 节', 2, 2)
    ON CONFLICT (course_id) DO NOTHING;
