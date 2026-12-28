package kr.edu.account;

import java.security.Principal;
import java.time.Clock;
import java.time.LocalDate;
import kr.edu.account.ActivityRoutes.Section;
import kr.edu.account.UserActivity.Period;
import kr.edu.common.Input;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class ActivityController {
    private final AccountView ui;
    private final UserActivity activity;
    private final Clock clock;

    ActivityController(AccountView ui, UserActivity activity, Clock clock) {
        this.ui = ui;
        this.activity = activity;
        this.clock = clock;
    }

    @GetMapping("/admin/history")
    String history(Principal principal, Model model,
                   @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                   @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
                   @RequestParam(required = false) Long actor, @RequestParam(required = false) Section menu,
                   @RequestParam(defaultValue = "1") long page) {
        ui.populate(model, principal);
        var period = period(from, to, model);
        model.addAttribute("actor", actor);
        model.addAttribute("menu", menu);
        model.addAttribute("actors", activity.actors());
        model.addAttribute("history", activity.history(period, actor, menu, page));
        return "account/activity-history";
    }

    @GetMapping("/admin/usage")
    String usage(Principal principal, Model model,
                 @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                 @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
                 @RequestParam(required = false) Section menu) {
        ui.populate(model, principal);
        var period = period(from, to, model);
        model.addAttribute("menu", menu);
        model.addAttribute("usage", activity.usage(period, menu));
        return "account/activity-usage";
    }

    private Period period(LocalDate from, LocalDate to, Model model) {
        LocalDate today = LocalDate.now(clock);
        LocalDate last = to == null ? today : to;
        Input.require(!last.isBefore(LocalDate.of(1000, 2, 1)) && !last.isAfter(today), "종료일을 확인해 주세요.");
        LocalDate first = from == null ? last.minusDays(29) : from;
        Input.require(!first.isBefore(LocalDate.of(1000, 1, 1)) && !first.isAfter(last), "시작일을 확인해 주세요.");
        var period = new Period(first, last);
        model.addAttribute("period", period);
        model.addAttribute("today", today);
        model.addAttribute("activityMenus", Section.values());
        return period;
    }
}
