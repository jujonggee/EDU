package kr.edu.learning;

import java.security.Principal;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import kr.edu.account.AccountView;
import kr.edu.account.ActivityTracking;
import kr.edu.common.SchoolGrades;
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
    private final LearningAreas areas;

    LearningController(AccountView view, Learning learning, StudyCatalog catalog, GuidedStudy study, LearningAreas areas) {
        this.view = view;
        this.learning = learning;
        this.catalog = catalog;
        this.study = study;
        this.areas = areas;
    }

    @GetMapping
    String home(Principal principal, Model model, @RequestParam(required = false) Integer grade,
                @RequestParam(required = false) StudyCatalog.Subject subject) {
        var account = view.populate(model, principal);
        long id = account.id();
        Integer preferred = grade == null ? account.defaultGrade() : grade;
        int number = preferred == null ? latestGrade(study.latestUnit(id)) : preferred;
        var selected = SchoolGrades.grade(number);
        var selectedAreas = areas.selected(number);
        boolean textbooksAllowed = model.getAttribute("menuAccess") instanceof Map<?, ?> access
            && Boolean.TRUE.equals(access.get("TEXTBOOKS"));
        var visibleAreas = areas.available(number).stream()
            .filter(area -> selectedAreas.contains(area.subject()) && (area.unitCount() > 0 || textbooksAllowed)).toList();
        var units = catalog.units(number).stream().filter(unit -> selectedAreas.contains(unit.subject())).toList();
        var unitProgress = study.progress(id);
        model.addAttribute("schools", SchoolGrades.schools());
        model.addAttribute("grade", selected);
        model.addAttribute("subject", subject);
        model.addAttribute("subjects", visibleAreas.stream().map(LearningAreas.Area::subject).toList());
        model.addAttribute("textbookAreas", visibleAreas.stream().filter(area -> textbooksAllowed
            && area.unitCount() == 0 && (subject == null || area.subject() == subject)).toList());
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
        if (latest == null) return SchoolGrades.FIRST;
        try {
            return catalog.unit(latest).grade();
        } catch (ResponseStatusException failure) {
            if (failure.getStatusCode() != HttpStatus.NOT_FOUND) throw failure;
            return SchoolGrades.FIRST;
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
