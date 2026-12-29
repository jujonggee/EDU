package kr.edu.learning;

import java.security.Principal;
import jakarta.servlet.http.HttpServletRequest;
import kr.edu.account.AccountView;
import kr.edu.account.ActivityTracking;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/learn")
class LearningController {
    private final AccountView view;
    private final Learning learning;
    private final StudyCatalog catalog;
    private final GuidedStudy study;

    LearningController(AccountView view, Learning learning, StudyCatalog catalog, GuidedStudy study) {
        this.view = view;
        this.learning = learning;
        this.catalog = catalog;
        this.study = study;
    }

    @GetMapping
    String home(Principal principal, Model model, @RequestParam(required = false) Integer grade,
                @RequestParam(required = false) StudyCatalog.Subject subject) {
        long id = view.populate(model, principal).id();
        String latest = grade == null ? study.latestUnit(id) : null;
        int number = grade != null ? grade : latestGrade(latest);
        var selected = catalog.grade(number);
        var units = catalog.units(number);
        var unitProgress = study.progress(id);
        model.addAttribute("schools", catalog.schools());
        model.addAttribute("grade", selected);
        model.addAttribute("subject", subject);
        model.addAttribute("subjects", units.stream().map(StudyCatalog.Unit::subject).distinct().toList());
        model.addAttribute("units", units.stream().filter(unit -> subject == null || unit.subject() == subject).toList());
        model.addAttribute("unitProgress", unitProgress);
        model.addAttribute("unitCount", units.size());
        model.addAttribute("finishedUnits", units.stream().filter(unit -> unitProgress.containsKey(unit.id())).count());
        var progress = learning.progress(id, 30);
        var lessons = learning.lessons(id);
        model.addAttribute("lessons", lessons);
        model.addAttribute("completed", lessons.stream().filter(Learning.Lesson::completed).count());
        model.addAttribute("progress", progress);
        model.addAttribute("next", learning.next(progress));
        model.addAttribute("concepts", Concept.values());
        return "learning/home";
    }

    private int latestGrade(String latest) {
        if (latest == null) return 1;
        try {
            return catalog.unit(latest).grade();
        } catch (ResponseStatusException failure) {
            if (failure.getStatusCode() != HttpStatus.NOT_FOUND) throw failure;
            return 1;
        }
    }

    @GetMapping("/lessons/{id}")
    String lesson(@PathVariable long id, Principal principal, Model model) {
        long learner = view.populate(model, principal).id();
        model.addAttribute("lesson", learning.lesson(id, learner));
        return "learning/lesson";
    }

    @PostMapping("/lessons/{id}/complete")
    String complete(@PathVariable long id, Principal principal) {
        learning.complete(AccountView.id(principal), id);
        return "redirect:/learn/lessons/" + id;
    }

    @PostMapping("/quiz")
    String start(@RequestParam Concept concept, Principal principal) {
        return "redirect:/learn/quiz/" + learning.start(AccountView.id(principal), concept);
    }

    @GetMapping("/quiz/{id}")
    String quiz(@PathVariable long id, Principal principal, Model model) {
        long learner = view.populate(model, principal).id();
        model.addAttribute("quiz", learning.quiz(learner, id));
        return "learning/quiz";
    }

    @PostMapping("/quiz/{id}")
    String submit(@PathVariable long id, @RequestParam int answer, Principal principal, HttpServletRequest request) {
        if (!learning.submit(AccountView.id(principal), id, answer)) ActivityTracking.noChange(request);
        return "redirect:/learn/quiz/" + id;
    }
}
