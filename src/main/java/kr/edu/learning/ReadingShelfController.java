package kr.edu.learning;

import java.security.Principal;
import java.util.Locale;
import kr.edu.account.AccountView;
import kr.edu.common.Input;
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
    String shelf(@RequestParam(defaultValue = "1") int grade,
                 @RequestParam(defaultValue = "") String language,
                 @RequestParam(defaultValue = "") String q, Principal principal, Model model) {
        long learner = view.populate(model, principal).id();
        model.addAttribute("grade", catalog.grade(grade));
        model.addAttribute("schools", catalog.schools());
        model.addAttribute("book", shelf.grade(grade));
        String search = Input.bounded(q.strip(), 100);
        String needle = search.toLowerCase(Locale.ROOT);
        var pool = shelf.recommendations(grade);
        model.addAttribute("poolSize", pool.size());
        model.addAttribute("languages", pool.stream().map(ReadingShelf.Recommendation::language).distinct().toList());
        model.addAttribute("selectedLanguage", language);
        model.addAttribute("search", search);
        model.addAttribute("recommendations", pool.stream()
            .filter(item -> language.isEmpty() || item.language().equals(language))
            .filter(item -> (item.title() + " " + item.author() + " " + item.genre()).toLowerCase(Locale.ROOT).contains(needle))
            .toList());
        model.addAttribute("originals", catalog.units(grade).stream()
            .filter(unit -> unit.subject() == StudyCatalog.Subject.READING).toList());
        model.addAttribute("readingProgress", study.progress(learner));
        return "learning/reading-shelf";
    }
}
