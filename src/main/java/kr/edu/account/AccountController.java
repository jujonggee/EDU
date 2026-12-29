package kr.edu.account;

import static kr.edu.account.AccountView.id;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import kr.edu.common.Crypto;
import kr.edu.common.Input;
import kr.edu.common.SchoolGrades;
import kr.edu.integration.Integrations;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class AccountController {
    private final AccountService accounts;
    private final AccountView ui;
    private final Integrations integrations;
    private final Crypto crypto;
    private final WebSecurity.RequestLimits limits;
    private final ManagementGroups groups;
    private final Passkeys passkeys;
    private final MenuAccess menus;

    AccountController(AccountView ui, AccountService accounts, Integrations integrations, Crypto crypto,
                      WebSecurity.RequestLimits limits, ManagementGroups groups, Passkeys passkeys, MenuAccess menus) {
        this.accounts = accounts;
        this.ui = ui;
        this.integrations = integrations;
        this.crypto = crypto;
        this.limits = limits;
        this.groups = groups;
        this.passkeys = passkeys;
        this.menus = menus;
    }

    @GetMapping("/login")
    String login(HttpServletRequest request, Model model) {
        if (request.getUserPrincipal() != null) return "redirect:/";
        model.addAttribute("passkeysEnabled", passkeys.enabled(request));
        model.addAttribute("recoveryEnabled", integrations.smsConfigured());
        return "account/login";
    }

    @GetMapping("/register")
    String register() { return "account/register"; }

    @PostMapping("/register")
    String register(@RequestParam Map<String, String> form, RedirectAttributes redirect) {
        accounts.register(new Input(form));
        redirect.addFlashAttribute("feedback", new Input(form).get("invitation").isBlank()
            ? "학생 가입 신청을 접수했습니다. 관리자가 승인하면 로그인할 수 있습니다." : "관리자 계정을 만들었습니다.");
        return "redirect:/login";
    }

    @GetMapping("/recover/{mode}")
    String recovery(@PathVariable String mode, Model model) {
        model.addAttribute("mode", mode);
        model.addAttribute("findId", purpose(mode).equals("ID"));
        return "account/recover";
    }

    @PostMapping("/recover/{mode}/send")
    String send(@PathVariable String mode, @RequestParam Map<String, String> form, HttpServletRequest request,
                RedirectAttributes redirect) {
        String purpose = purpose(mode);
        var input = new Input(form);
        String phone = Input.phone(input.get("phone"));
        if (!limits.take("recovery:" + crypto.lookup("phone", phone), 3, Duration.ofMinutes(20))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "잠시 뒤 인증번호를 다시 요청해 주세요.");
        }
        accounts.requestRecovery(input, purpose, request.getSession().getId());
        redirect.addFlashAttribute("feedback", "등록 정보가 일치하면 문자 인증번호가 발송됩니다. 5분 이내에 입력해 주세요.");
        return "redirect:/recover/" + mode;
    }

    @PostMapping("/recover/{mode}/verify")
    String verify(@PathVariable String mode, @RequestParam Map<String, String> form, HttpServletRequest request,
                  RedirectAttributes redirect) {
        var result = accounts.recover(new Input(form), purpose(mode), request.getSession().getId());
        redirect.addFlashAttribute("feedback", result.orElse("인증번호를 확인해 주세요. 필요하면 인증번호를 다시 요청하세요."));
        return result.isPresent() ? "redirect:/login" : "redirect:/recover/" + mode;
    }

    @GetMapping("/")
    String home(Principal principal, Model model) {
        String target = menus.home(accounts.get(id(principal)));
        if (!target.equals("/")) {
            return "redirect:" + target;
        }
        ui.populate(model, principal);
        return "account/no-menus";
    }

    @GetMapping("/admin/accounts")
    String admin(Principal principal, @RequestParam(required = false) Long edit,
                 @RequestParam(required = false) Long groupEdit, Model model) {
        Account admin = ui.populate(model, principal);
        var memberships = groups.memberships();
        List<UserRow> rows = accounts.all().stream().map(a -> userRow(a, memberships.get(a.id))).toList();
        var groupList = groups.all();
        model.addAttribute("actorId", admin.id);
        model.addAttribute("roles", Account.Role.values());
        model.addAttribute("schools", SchoolGrades.schools());
        model.addAttribute("edit", edit == null ? null : rows.stream().filter(row -> row.id() == edit)
            .findFirst().orElseThrow(Input::missing));
        model.addAttribute("rows", rows);
        model.addAttribute("groups", groupList);
        model.addAttribute("groupEdit", groupEdit == null ? null : groupList.stream()
            .filter(group -> group.id() == groupEdit).findFirst().orElseThrow(Input::missing));
        model.addAttribute("groupCandidates", rows.stream().filter(row -> row.role().managesGroups()).toList());
        return "account/admin";
    }

    @PostMapping("/admin/groups")
    String saveGroup(Principal principal, @RequestParam(required = false) Long id, @RequestParam String name,
                     @RequestParam(required = false) List<Long> members, RedirectAttributes redirect, HttpServletRequest request) {
        long group = groups.save(id(principal), id, name, members == null ? List.of() : members);
        ActivityTracking.target(request, "그룹", group);
        redirect.addFlashAttribute("feedback", "사용자 그룹을 저장했습니다.");
        return "redirect:/admin/accounts#management-groups";
    }

    @PostMapping("/admin/groups/{id}/delete")
    String deleteGroup(Principal principal, @PathVariable long id, RedirectAttributes redirect) {
        groups.delete(id(principal), id);
        redirect.addFlashAttribute("feedback", "사용자 그룹을 해제했습니다.");
        return "redirect:/admin/accounts#management-groups";
    }

    @PostMapping("/admin/accounts")
    String createUser(Principal principal, @RequestParam Map<String, String> form, RedirectAttributes redirect,
                      HttpServletRequest request) {
        long user = accounts.createUser(id(principal), new Input(form));
        ActivityTracking.target(request, "사용자", user);
        redirect.addFlashAttribute("feedback", "사용자 계정을 등록했습니다.");
        return "redirect:/admin/accounts";
    }

    @PostMapping("/admin/accounts/{id}")
    String updateUser(Principal principal, @PathVariable long id, @RequestParam Map<String, String> form,
                      RedirectAttributes redirect) {
        accounts.updateUser(id(principal), id, new Input(form));
        redirect.addFlashAttribute("feedback", "사용자 정보를 저장했습니다.");
        return "redirect:/admin/accounts";
    }

    @PostMapping("/admin/accounts/{id}/delete")
    String deleteUser(Principal principal, @PathVariable long id, RedirectAttributes redirect) {
        accounts.deleteUser(id(principal), id);
        redirect.addFlashAttribute("feedback", "사용자 계정을 삭제했습니다.");
        return "redirect:/admin/accounts";
    }

    @PostMapping("/admin/invitations")
    String invite(Principal principal, @RequestParam String password, RedirectAttributes redirect) {
        if (!limits.take("admin-invite:" + id(principal), 10, Duration.ofMinutes(10))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "잠시 뒤 다시 시도해 주세요.");
        }
        redirect.addFlashAttribute("feedback", "1시간 동안 유효한 1회용 관리자 초대 코드 " + accounts.createInvitation(id(principal), password));
        return "redirect:/admin/accounts";
    }

    @PostMapping("/admin/accounts/{id}/enabled")
    String enabled(Principal principal, @PathVariable long id, @RequestParam boolean enabled) {
        accounts.enabled(id(principal), id, enabled);
        return "redirect:/admin/accounts";
    }

    @GetMapping("/settings")
    String settings(Principal principal, HttpServletRequest request, Model model) {
        Account account = ui.populate(model, principal);
        boolean enabled = DelegatedLogin.delegation(principal) == null && passkeys.enabled(request);
        model.addAttribute("passkeysEnabled", enabled);
        model.addAttribute("registeredPasskeys", enabled ? passkeys.registered(account) : List.of());
        return "account/settings";
    }

    private UserRow userRow(Account account, ManagementGroups.Group group) {
        var grade = account.defaultGrade() == null ? null : SchoolGrades.grade(account.defaultGrade());
        return new UserRow(account.id, accounts.login(account), accounts.name(account), accounts.phone(account),
            account.role, account.enabled, group, grade);
    }

    private static String purpose(String mode) {
        return switch (mode) {
            case "id" -> "ID";
            case "password" -> "RESET";
            default -> throw Input.missing();
        };
    }

    record UserRow(long id, String login, String name, String phone, Account.Role role, boolean enabled,
                   ManagementGroups.Group group, SchoolGrades.Grade defaultGrade) { }
}
