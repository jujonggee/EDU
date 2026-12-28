package kr.edu.learning;

import java.security.Principal;
import kr.edu.account.AccountView;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class ReadingShelfController {
    private final AccountView view;
    private final StudyCatalog catalog;
    private final GuidedStudy study;
    private final ReadingShelf shelf;

    ReadingShelfController(AccountView view, StudyCatalog catalog, GuidedStudy study, ReadingShelf shelf) {
        this.view = view;
        this.catalog = catalog;
        this.study = study;
        this.shelf = shelf;
    }

    @GetMapping("/learn/reading")
    String shelf(@RequestParam(defaultValue = "1") int grade, Principal principal, Model model) {
        long learner = view.populate(model, principal).id();
        model.addAttribute("grade", catalog.grade(grade));
        model.addAttribute("schools", catalog.schools());
        model.addAttribute("book", shelf.grade(grade));
        model.addAttribute("originals", catalog.units(grade).stream()
            .filter(unit -> unit.subject() == StudyCatalog.Subject.READING).toList());
        model.addAttribute("readingProgress", study.progress(learner));
        return "learning/reading-shelf";
    }
}
