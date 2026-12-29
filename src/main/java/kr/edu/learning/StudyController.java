package kr.edu.learning;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.Map;
import java.util.UUID;
import kr.edu.account.AccountView;
import kr.edu.account.ActivityTracking;
import kr.edu.account.MenuAccess;
import kr.edu.account.MenuAccess.Menu;
import kr.edu.common.Input;
import kr.edu.common.SchoolGrades;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/learn/course")
class StudyController {
    private final AccountView view;
    private final StudyCatalog catalog;
    private final GuidedStudy study;
    private final TextbookLibrary textbooks;
    private final StarterLessons starters;
    private final ReadingShelf shelf;
    private final MenuAccess menus;

    StudyController(AccountView view, StudyCatalog catalog, GuidedStudy study, TextbookLibrary textbooks,
                    StarterLessons starters, ReadingShelf shelf, MenuAccess menus) {
        this.view = view;
        this.catalog = catalog;
        this.study = study;
        this.textbooks = textbooks;
        this.starters = starters;
        this.shelf = shelf;
        this.menus = menus;
    }

    @GetMapping("/{id}")
    String unit(@PathVariable String id, @RequestParam(required = false) UUID result,
                @RequestParam(required = false) Long editionId,
                Principal principal, Model model) {
        var menu = unitMenu(id, editionId);
        menus.require(principal, menu);
        long learner = view.populate(model, principal).id();
        var unit = catalog.unit(id);
        model.addAttribute("unit", unit);
        var edition = attachedEdition(id, editionId);
        model.addAttribute("edition", edition);
        model.addAttribute("editionContext", editionId != null && edition != null ? editionId : null);
        model.addAttribute("readingBook", shelf.byUnit(id));
        model.addAttribute("courseSection", switch (menu) {
            case TEXTBOOKS -> "textbooks";
            case READING -> "reading";
            default -> "learn";
        });
        model.addAttribute("grade", SchoolGrades.grade(unit.grade()));
        model.addAttribute("submission", UUID.randomUUID());
        model.addAttribute("recentAttempts", study.recent(learner, unit));
        if (result != null) model.addAttribute("result", study.result(learner, unit, result));
        return "learning/course";
    }

    @PostMapping("/{id}")
    String submit(@PathVariable String id, @RequestParam UUID submission,
                  @RequestParam(required = false) Long editionId,
                  @RequestParam Map<String, String> fields, Principal principal, HttpServletRequest request) {
        menus.require(principal, unitMenu(id, editionId));
        var unit = catalog.unit(id);
        var edition = attachedEdition(id, editionId);
        if (!study.submit(AccountView.id(principal), unit, submission, fields)) ActivityTracking.noChange(request);
        String context = editionId != null && edition != null ? "&editionId=" + editionId : "";
        return "redirect:/learn/course/" + unit.id() + "?result=" + submission + context + "#check";
    }

    private TextbookLibrary.Edition attachedEdition(String id, Long editionId) {
        var edition = textbooks.editionFor(id);
        if (editionId == null) return edition;
        if (edition != null) {
            if (edition.id() != editionId) throw Input.missing();
            return edition;
        }
        var requested = textbooks.edition(editionId);
        if (!id.equals(starters.forEdition(requested))) throw Input.missing();
        return requested;
    }

    private Menu unitMenu(String id, Long editionId) {
        if (shelf.byUnit(id) != null) return Menu.READING;
        if (editionId != null || id.startsWith("book-") || starters.unit(id) != null) return Menu.TEXTBOOKS;
        return Menu.LEARN;
    }
}
