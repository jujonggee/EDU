package kr.edu.account;

import java.security.Principal;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import kr.edu.account.Account.Role;
import kr.edu.account.MenuAccess.Menu;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.server.ResponseStatusException;

@Controller
class MenuController {
    private final AccountView ui;
    private final AccountService accounts;
    private final MenuAccess menus;
    private final PermissionBundles bundles;

    MenuController(AccountView ui, AccountService accounts, MenuAccess menus,
                   PermissionBundles bundles) {
        this.ui = ui;
        this.accounts = accounts;
        this.menus = menus;
        this.bundles = bundles;
    }

    @GetMapping("/admin/menus")
    String manage(Principal principal, @RequestParam(required = false) Long user,
                  @RequestParam(required = false) Long bundle,
                  @RequestParam(defaultValue = "TENANT") Role role, Model model) {
        long actorId = ui.populate(model, principal).id();
        var global = menus.globalSettings();
        model.addAttribute("navigationOrder", menus.navigation());
        model.addAttribute("menuRows", Arrays.stream(Menu.values())
            .map(menu -> new MenuRow(menu, global.getOrDefault(menu, true), true, false, false)).toList());
        var users = accounts.all().stream()
            .map(account -> new UserOption(account.id(), accounts.name(account), accounts.login(account), account.role()))
            .toList();
        model.addAttribute("users", users);
        model.addAttribute("roles", List.of(Role.TENANT, Role.VENDOR, Role.OWNER, Role.ADMIN));
        var editor = bundles.editor(bundle, role);
        model.addAttribute("permissionBundles", bundles.forRole(editor.role()));
        model.addAttribute("bundleEditor", editor);
        model.addAttribute("bundleMenus", bundles.availableMenus(editor.role()));
        model.addAttribute("selectedUser", user);
        if (user != null) {
            var account = accounts.get(user);
            var permissions = menus.permissions(user);
            var bundleGrants = menus.bundleGrants(account);
            model.addAttribute("userRole", account.role());
            model.addAttribute("userBundles", bundles.forRole(account.role()));
            model.addAttribute("assignedBundles", bundles.assigned(user));
            model.addAttribute("userMenus", Arrays.stream(Menu.values()).filter(menu -> menu.eligible(account.role()))
                .map(menu -> {
                    boolean granted = bundleGrants.contains(menu);
                    return new MenuRow(menu, global.getOrDefault(menu, true),
                        granted || permissions.getOrDefault(menu, true), menu == Menu.MENUS && user == actorId, granted);
                }).toList());
        }
        return "account/menus";
    }

    @PostMapping("/admin/menus/permission-bundles")
    String saveBundle(@RequestParam(required = false) Long id, @RequestParam Role role, @RequestParam String name,
                      @RequestParam(defaultValue = "false") boolean defaultForRole,
                      @RequestParam(required = false) Set<Menu> menu, RedirectAttributes redirect) {
        long bundle = bundles.save(id, role, name, defaultForRole, Objects.requireNonNullElse(menu, Set.of()));
        redirect.addAttribute("bundle", bundle);
        redirect.addAttribute("role", role);
        redirect.addFlashAttribute("feedback", "권한 묶음을 저장했습니다.");
        return "redirect:/admin/menus#permission-bundles";
    }

    @PostMapping("/admin/menus/users/{user}/bundles")
    String assignBundles(@PathVariable long user, @RequestParam(required = false) Set<Long> bundle,
                         RedirectAttributes redirect) {
        bundles.assign(user, Objects.requireNonNullElse(bundle, Set.of()));
        redirect.addAttribute("user", user);
        redirect.addFlashAttribute("feedback", "사용자에게 부여한 권한 묶음을 저장했습니다.");
        return "redirect:/admin/menus#user-menus";
    }

    @PostMapping("/admin/menus/order/{item}")
    String move(@PathVariable MenuAccess.Navigation item, @RequestParam MenuAccess.Direction direction,
                RedirectAttributes redirect) {
        menus.move(item, direction);
        redirect.addFlashAttribute("feedback", "메뉴 순서를 저장했습니다.");
        return "redirect:/admin/menus#menu-order";
    }

    @PostMapping("/admin/menus/{menu}")
    String enabled(@PathVariable Menu menu, @RequestParam boolean enabled, RedirectAttributes redirect) {
        if (!enabled && !menu.canDisableGlobally()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "메뉴 관리는 사용자별로 설정해 주세요.");
        }
        menus.setEnabled(menu, enabled);
        redirect.addFlashAttribute("feedback", "메뉴 사용 설정을 저장했습니다.");
        return "redirect:/admin/menus";
    }

    @PostMapping("/admin/menus/users/{user}/{menu}")
    String permission(@PathVariable long user, @PathVariable Menu menu, @RequestParam boolean allowed, Principal principal,
                      RedirectAttributes redirect) {
        if (!allowed && menu == Menu.MENUS && user == AccountView.id(principal)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "자신의 메뉴 관리 권한은 해제할 수 없습니다.");
        }
        menus.setAllowed(accounts.get(user), menu, allowed);
        redirect.addFlashAttribute("feedback", "사용자 메뉴 권한을 저장했습니다.");
        redirect.addAttribute("user", user);
        return "redirect:/admin/menus#user-menus";
    }

    record MenuRow(Menu menu, boolean enabled, boolean allowed, boolean locked, boolean bundleGranted) { }
    record UserOption(long id, String name, String login, Account.Role role) { }
}
