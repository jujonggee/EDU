package kr.edu.learning;

import java.security.Principal;
import java.util.List;
import kr.edu.account.Account;
import kr.edu.account.AccountView;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class ReportsController {
    private final AccountView view;
    private final Records records;
    private final JdbcClient db;
    private final Learning learning;
    private final GuidedStudy study;

    ReportsController(AccountView view, Records records, JdbcClient db, Learning learning, GuidedStudy study) {
        this.view = view;
        this.records = records;
        this.db = db;
        this.learning = learning;
        this.study = study;
    }

    @GetMapping("/reports")
    String report(Principal principal, Model model, @RequestParam(required = false) Long student,
                  @RequestParam(defaultValue = "7") int days) {
        Input.require(days == 7 || days == 30, "7일 또는 30일을 선택해 주세요.");
        var account = view.populate(model, principal);
        var students = account.role() == Account.Role.VENDOR ? db.sql("""
            SELECT s.id,s.name_cipher FROM edu_guardian g JOIN tb_account s ON g.student_id=s.id
            WHERE guardian_id=? AND s.enabled=TRUE AND s.role='TENANT' ORDER BY s.id
            """).param(account.id()).query((rs, n) -> new Student(rs.getLong(1), rs.getString(2))).list() : List.<Student>of();
        var named = students.stream().map(s -> label(s.id(), s.cipher())).toList();
        Long learner = account.role() == Account.Role.VENDOR ? student : Long.valueOf(account.id());
        if (student != null && (account.role() == Account.Role.VENDOR
                ? students.stream().noneMatch(s -> s.id() == student) : account.id() != student)) throw Input.missing();
        if (learner == null && !students.isEmpty()) learner = students.get(0).id();
        if (learner != null) {
            var progress = learning.progress(learner, days);
            model.addAttribute("progress", progress);
            model.addAttribute("next", learning.next(progress));
            model.addAttribute("courseSummary", study.summary(learner, days));
        }
        model.addAttribute("students", named);
        model.addAttribute("selected", learner);
        model.addAttribute("days", days);
        return "learning/reports";
    }

    @GetMapping("/admin/guardians")
    String guardians(Principal principal, Model model) {
        view.populate(model, principal);
        model.addAttribute("guardians", options("VENDOR"));
        model.addAttribute("children", options("TENANT"));
        model.addAttribute("links", db.sql("""
            SELECT g.guardian_id,g.student_id,p.name_cipher AS guardian,s.name_cipher AS student
            FROM edu_guardian g JOIN tb_account p ON p.id=g.guardian_id JOIN tb_account s ON s.id=g.student_id
            ORDER BY g.guardian_id,g.student_id LIMIT 500
            """).query((rs,n) -> new Link(label(rs.getLong(1),rs.getString(3)),label(rs.getLong(2),rs.getString(4)))).list());
        return "learning/guardians";
    }

    @Transactional
    @PostMapping("/admin/guardians")
    public String link(@RequestParam long guardian, @RequestParam long student,
                       @RequestParam(defaultValue = "false") boolean verified) {
        Input.require(verified, "보호자와 학생의 관계를 먼저 확인해 주세요.");
        var roles = records.list("SELECT id,role FROM tb_account WHERE id IN (?,?) AND enabled=TRUE ORDER BY id FOR UPDATE",
            guardian, student);
        Input.require(roles.stream().anyMatch(r -> Records.number(r,"id") == guardian && "VENDOR".equals(r.get("role")))
            && roles.stream().anyMatch(r -> Records.number(r,"id") == student && "TENANT".equals(r.get("role"))),
            "활성 학부모와 학생 계정을 선택해 주세요.");
        if (db.sql("SELECT student_id FROM edu_guardian WHERE guardian_id=? AND student_id=?").params(guardian, student)
                .query(Long.class).optional().isEmpty()) records.write("INSERT INTO edu_guardian VALUES(?,?)", guardian, student);
        return "redirect:/admin/guardians";
    }

    @PostMapping("/admin/guardians/remove")
    String unlink(@RequestParam long guardian, @RequestParam long student) {
        Records.requireAffected(records.write("DELETE FROM edu_guardian WHERE guardian_id=? AND student_id=?", guardian, student));
        return "redirect:/admin/guardians";
    }

    private List<Named> options(String role) {
        return db.sql("SELECT id,name_cipher FROM tb_account WHERE role=? AND enabled=TRUE ORDER BY id")
            .param(role).query((rs,n) -> label(rs.getLong(1),rs.getString(2))).list();
    }

    private Named label(long id, String cipher) {
        var revealed = records.reveal(new java.util.HashMap<>(java.util.Map.of("name_cipher", cipher)), "name");
        return new Named(id, revealed.get("name").toString());
    }

    record Student(long id, String cipher) {}
    record Named(long id, String name) {}
    record Link(Named guardian, Named student) {}
}
