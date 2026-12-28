package kr.edu.learning;

import java.security.Principal;
import kr.edu.account.AccountView;
import kr.edu.common.Input;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/tutor")
class CoachingController {
    enum Mode {
        MATH("수학 힌트"), ENGLISH("영어 역할극 연습"), WRITING("독서·논술 점검");
        private final String label;
        Mode(String label) { this.label = label; }
        public String label() { return label; }
    }

    private final AccountView view;

    CoachingController(AccountView view) { this.view = view; }

    @GetMapping
    String form(Principal principal, Model model) {
        view.populate(model, principal);
        model.addAttribute("modes", Mode.values());
        model.addAttribute("concepts", Concept.values());
        return "learning/tutor";
    }

    @PostMapping
    String coach(Principal principal, @RequestParam Mode mode, @RequestParam Concept concept,
                 @RequestParam(defaultValue = "1") int stage, Model model) {
        Input.require(stage >= 1 && stage <= 3, "연습 단계를 선택해 주세요.");
        String prompt = switch (mode) {
            case MATH -> switch (concept) {
                case FRACTIONS -> new String[]{"나누는 수는 어떤 분수인가요?", "나누는 수의 분모와 분자를 바꾸면 무엇이 되나요?", "처음 수에 그 역수를 곱하면 어떤 식이 되나요?"}[stage-1];
                case EQUATIONS -> new String[]{"문제에서 구하려는 값은 어떤 문자로 표시되어 있나요?", "양쪽에 같은 연산을 해서 왼쪽의 상수를 없애 볼까요?", "구한 값을 원래 식에 넣으면 양쪽 값이 같은가요?"}[stage-1];
                case PERCENT -> new String[]{"전체의 양은 얼마인가요?", "백분율을 분모가 100인 분수로 어떻게 쓰나요?", "그 비율을 전체에 곱한 식을 써 볼까요?"}[stage-1];
            };
            case ENGLISH -> new String[]{"Welcome! What would you like to order?", "Would you like anything to drink with that?", "That's all? Would you like to eat here or take it to go?"}[stage-1];
            case WRITING -> new String[]{"글의 핵심 주장을 한 문장으로 정리해 보세요.", "그 주장을 뒷받침하는 장면이나 근거를 한 가지 골라 설명해 보세요.", "문단을 다시 읽고 주장과 근거를 이어 주는 표현을 추가해 보세요."}[stage-1];
        };
        model.addAttribute("answer", prompt);
        model.addAttribute("mode", mode);
        model.addAttribute("concept", concept);
        model.addAttribute("stage", stage);
        return form(principal, model);
    }
}