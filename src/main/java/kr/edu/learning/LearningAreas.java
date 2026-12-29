package kr.edu.learning;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import kr.edu.common.Input;
import kr.edu.common.SchoolGrades;
import kr.edu.learning.StudyCatalog.Subject;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LearningAreas {
    record Area(Subject subject, int unitCount, Integer textbookSemester) {}

    private final JdbcClient db;
    private final StudyCatalog catalog;

    LearningAreas(JdbcClient db, StudyCatalog catalog) {
        this.db = db;
        this.catalog = catalog;
    }

    List<Area> available(int grade) {
        var units = new EnumMap<Subject, Integer>(Subject.class);
        catalog.units(grade).forEach(unit -> units.merge(unit.subject(), 1, Integer::sum));
        var semesters = new EnumMap<Subject, Integer>(Subject.class);
        db.sql("SELECT subject, MIN(semester) FROM tb_textbook_edition WHERE grade=? GROUP BY subject")
            .param(grade).query((rs, row) -> Map.entry(Subject.valueOf(rs.getString(1)), rs.getInt(2)))
            .list().forEach(entry -> semesters.put(entry.getKey(), entry.getValue()));
        return Arrays.stream(Subject.values())
            .filter(subject -> units.containsKey(subject) || semesters.containsKey(subject))
            .map(subject -> new Area(subject, units.getOrDefault(subject, 0), semesters.get(subject))).toList();
    }

    Set<Subject> selected(int grade) {
        var rows = db.sql("""
            SELECT chosen.subject FROM tb_grade_learning_area area
            LEFT JOIN tb_grade_learning_area_subject chosen ON chosen.grade=area.grade
            WHERE area.grade=?
            """).param(grade).query((rs, row) -> Optional.ofNullable(rs.getString(1))).list();
        var subjects = EnumSet.noneOf(Subject.class);
        if (rows.isEmpty()) catalog.units(grade).forEach(unit -> subjects.add(unit.subject()));
        else rows.stream().flatMap(Optional::stream).map(Subject::valueOf).forEach(subjects::add);
        return subjects;
    }

    @Transactional
    public void save(int grade, Set<Subject> selected) {
        SchoolGrades.grade(grade);
        var available = EnumSet.noneOf(Subject.class);
        available(grade).forEach(area -> available.add(area.subject()));
        Input.require(available.containsAll(selected), "해당 학년에 등록된 학습 영역을 선택해 주세요.");
        db.sql("INSERT INTO tb_grade_learning_area(grade) VALUES(?) ON DUPLICATE KEY UPDATE grade=VALUES(grade)")
            .param(grade).update();
        db.sql("DELETE FROM tb_grade_learning_area_subject WHERE grade=?").param(grade).update();
        for (Subject subject : selected) {
            db.sql("INSERT INTO tb_grade_learning_area_subject(grade,subject) VALUES(?,?)")
                .params(grade, subject.name()).update();
        }
    }

    @Transactional
    public void reset(int grade) {
        SchoolGrades.grade(grade);
        db.sql("DELETE FROM tb_grade_learning_area WHERE grade=?").param(grade).update();
    }
}
