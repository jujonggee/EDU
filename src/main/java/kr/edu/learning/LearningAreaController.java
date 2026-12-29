package kr.edu.learning;

import java.security.Principal;
import java.util.Set;
import kr.edu.account.AccountView;
import kr.edu.common.SchoolGrades;
import kr.edu.learning.StudyCatalog.Subject;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/curriculum/areas")
class LearningAreaController {
    private final AccountView view;
    private final LearningAreas areas;

    LearningAreaController(AccountView view, LearningAreas areas) {
        this.view = view;
        this.areas = areas;
    }

    @GetMapping
    String configure(@RequestParam(defaultValue = "1") int grade, Principal principal, Model model) {
        view.populate(model, principal);
        model.addAttribute("grade", SchoolGrades.grade(grade));
        model.addAttribute("schools", SchoolGrades.schools());
        model.addAttribute("areas", areas.available(grade));
        model.addAttribute("selected", areas.selected(grade));
        return "learning/areas/configure";
    }

    @PostMapping("/{grade}")
    String save(@PathVariable int grade, @RequestParam(required = false) Set<Subject> subject,
                RedirectAttributes redirect) {
        areas.save(grade, subject == null ? Set.of() : subject);
        redirect.addAttribute("grade", grade);
        redirect.addFlashAttribute("feedback", "학습 영역을 저장했습니다.");
        return "redirect:/admin/curriculum/areas";
    }

    @PostMapping("/{grade}/reset")
    String reset(@PathVariable int grade, RedirectAttributes redirect) {
        areas.reset(grade);
        redirect.addAttribute("grade", grade);
        redirect.addFlashAttribute("feedback", "기본 학습 영역을 복원했습니다.");
        return "redirect:/admin/curriculum/areas";
    }
}
