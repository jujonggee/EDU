package kr.edu.account;

import java.security.Principal;
import java.util.Objects;
import kr.edu.common.SchoolGrades;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

@Component
public class AccountView {
    private final AccountService accounts;
    private final MenuAccess menus;

    AccountView(AccountService accounts, MenuAccess menus) {
        this.accounts = accounts;
        this.menus = menus;
    }

    public Account populate(Model model, Principal principal) {
        Account account = accounts.get(id(principal));
        model.addAttribute("role", account.role.name());
        if (account.role() == Account.Role.TENANT) {
            model.addAttribute("studentGrade", SchoolGrades.grade(Objects.requireNonNullElse(account.defaultGrade(), SchoolGrades.FIRST)));
        }
        model.addAttribute("delegatedLogin", DelegatedLogin.delegation(principal) != null);
        var access = menus.visible(account);
        model.addAttribute("menuAccess", access);
        model.addAttribute("navigationMenus", menus.navigation(access));
        model.addAttribute("canManageGroups", account.role.managesGroups());
        model.addAttribute("displayName", accounts.name(account));
        return account;
    }

    public static long id(Principal principal) { return Long.parseLong(principal.getName()); }
}
