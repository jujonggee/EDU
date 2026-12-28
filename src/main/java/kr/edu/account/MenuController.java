package kr.edu.account;

import java.security.Principal;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import kr.edu.account.MenuAccess.Menu;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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
                  @RequestParam(required = false) Long bundle, Model model) {
        ui.populate(model, principal);
        var global = menus.globalSettings();
        model.addAttribute("navigationOrder", menus.navigation());
        model.addAttribute("menuRows", Arrays.stream(Menu.values())
            .map(menu -> new MenuRow(menu, global.getOrDefault(menu, true), true, false, false)).toList());
        var users = accounts.all().stream()
            .map(account -> new UserOption(account.id(), accounts.name(account), accounts.login(account), account.role()))
            .toList();
        model.addAttribute("users", users);
        model.addAttribute("permissionBundles", bundles.all());
        model.addAttribute("bundleEditor", bundles.editor(bundle));
        model.addAttribute("bundleMenus", bundles.availableMenus());
        model.addAttribute("selectedUser", user);
        if (user != null) {
            var account = accounts.get(user);
            var permissions = menus.permissions(user);
            var bundleGrants = menus.bundleGrants(account);
            boolean landlord = account.role() == Account.Role.OWNER;
            model.addAttribute("canAssignBundles", landlord);
            if (landlord) model.addAttribute("assignedBundles", bundles.assigned(user));
            model.addAttribute("userMenus", Arrays.stream(Menu.values()).filter(menu -> menu.eligible(account.role()))
                .map(menu -> {
                    boolean granted = bundleGrants.contains(menu);
                    return new MenuRow(menu, global.getOrDefault(menu, true),
                        granted || permissions.getOrDefault(menu, true), false, granted);
                }).toList());
        }
        return "account/menus";
    }

    @PostMapping("/admin/menus/permission-bundles")
    String saveBundle(@RequestParam(required = false) Long id, @RequestParam String name,
                      @RequestParam(required = false) Set<Menu> menu, RedirectAttributes redirect) {
        long bundle = bundles.save(id, name, Objects.requireNonNullElse(menu, Set.of()));
        redirect.addAttribute("bundle", bundle);
        redirect.addFlashAttribute("feedback", "권한 묶음을 저장했습니다.");
        return "redirect:/admin/menus#permission-bundles";
    }

    @PostMapping("/admin/menus/users/{user}/bundles")
    String assignBundles(@PathVariable long user, @RequestParam(required = false) Set<Long> bundle,
                         RedirectAttributes redirect) {
        bundles.assign(user, Objects.requireNonNullElse(bundle, Set.of()));
        redirect.addAttribute("user", user);
        redirect.addFlashAttribute("feedback", "교사에게 부여한 권한 묶음을 저장했습니다.");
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
        menus.setEnabled(menu, enabled);
        redirect.addFlashAttribute("feedback", "메뉴 사용 설정을 저장했습니다.");
        return "redirect:/admin/menus";
    }

    @PostMapping("/admin/menus/users/{user}/{menu}")
    String permission(@PathVariable long user, @PathVariable Menu menu, @RequestParam boolean allowed,
                      RedirectAttributes redirect) {
        menus.setAllowed(accounts.get(user), menu, allowed);
        redirect.addFlashAttribute("feedback", "사용자 메뉴 권한을 저장했습니다.");
        redirect.addAttribute("user", user);
        return "redirect:/admin/menus#user-menus";
    }

    record MenuRow(Menu menu, boolean enabled, boolean allowed, boolean shared, boolean bundleGranted) { }
    record UserOption(long id, String name, String login, Account.Role role) { }
}
