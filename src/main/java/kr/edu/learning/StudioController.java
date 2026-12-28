package kr.edu.learning;

import java.security.Principal;
import kr.edu.account.AccountView;
import kr.edu.account.ActivityTracking;
import kr.edu.common.Input;
import kr.edu.common.Records;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/studio")
class StudioController {
    private final AccountView view;
    private final Records records;

    StudioController(AccountView view, Records records) {
        this.view = view;
        this.records = records;
    }

    @GetMapping
    String list(Principal principal, Model model, @RequestParam(required = false) Long edit) {
        long owner = view.populate(model, principal).id();
        model.addAttribute("concepts", Concept.values());
        model.addAttribute("drafts", records.list("""
            SELECT id,title,status,source_reference FROM edu_lesson
            WHERE author_id=? AND status<>'ARCHIVED' ORDER BY id DESC LIMIT 100
            """, owner));
        if (edit != null) model.addAttribute("edit", records.one("""
            SELECT id,title,body,source_reference,status FROM edu_lesson
            WHERE author_id=? AND id=? AND status<>'ARCHIVED'
            """, owner, edit));
        return "learning/studio";
    }

    @PostMapping
    String create(Principal principal, @RequestParam Concept concept, @RequestParam String title, @RequestParam String source,
                  @RequestParam String objective, @RequestParam(defaultValue = "false") boolean rights, HttpServletRequest request) {
        long owner = AccountView.id(principal);
        String name = required(title, 120), reference = required(source, 250), goal = required(objective, 4000);
        Input.require(rights, "직접 작성했거나 이용 권한이 있는 자료인지 확인해 주세요.");
        var example = concept.generate();
        String body = "학습 목표\n" + goal + "\n\n판서 1 · " + concept.label() + "\n" + example.question()
            + "\n\n판서 2 · 단계별 힌트\n" + example.hint() + "\n\n판서 3 · 풀이 확인\n" + example.explanation();
        long id = records.insert("""
            INSERT INTO edu_lesson(author_id,concept,title,body,source_reference) VALUES(?,?,?,?,?)
            """, owner, concept.name(), name, body, reference);
        ActivityTracking.target(request, "강의", id);
        return "redirect:/studio?edit=" + id + "#draft";
    }

    @PostMapping("/{id}/edit")
    String edit(Principal principal, @PathVariable long id, @RequestParam String title, @RequestParam String body,
                @RequestParam String source, RedirectAttributes redirect) {
        Records.requireAffected(records.write("""
            UPDATE edu_lesson SET title=?,body=?,source_reference=?
            WHERE id=? AND author_id=? AND status='DRAFT'
            """, required(title,120), required(body,8000), required(source,250), id, AccountView.id(principal)));
        redirect.addFlashAttribute("feedback", "강의 초안을 저장했습니다.");
        return "redirect:/studio?edit=" + id + "#draft";
    }

    @PostMapping("/{id}/publish")
    String publish(Principal principal, @PathVariable long id, @RequestParam(defaultValue = "false") boolean reviewed,
                   RedirectAttributes redirect) {
        Input.require(reviewed, "교육과정, 저작권, 대본과 정답을 검수해 주세요.");
        Records.requireAffected(records.write("""
            UPDATE edu_lesson SET status='PUBLISHED' WHERE id=? AND author_id=? AND status='DRAFT'
            """, id, AccountView.id(principal)));
        redirect.addFlashAttribute("feedback", "검수한 강의를 공개했습니다.");
        return "redirect:/studio";
    }

    @PostMapping("/{id}/delete")
    String delete(Principal principal, @PathVariable long id) {
        Records.requireAffected(records.write("""
            UPDATE edu_lesson SET status='ARCHIVED' WHERE id=? AND author_id=? AND status<>'ARCHIVED'
            """, id, AccountView.id(principal)));
        return "redirect:/studio";
    }

    private static String required(String input, int length) {
        String text = Input.bounded(input.strip(), length);
        Input.require(!text.isBlank(), "빈 항목을 채워 주세요.");
        return text;
    }
}