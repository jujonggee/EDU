package kr.edu.account;

import java.security.Principal;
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
        model.addAttribute("delegatedLogin", DelegatedLogin.delegation(principal) != null);
        var access = menus.visible(account);
        model.addAttribute("menuAccess", access);
        var navigation = menus.navigation(account, access);
        model.addAttribute("navigationMenus", DelegatedLogin.delegation(principal) == null ? navigation
            : navigation.stream().filter(item -> !java.util.Set.of("learn", "textbooks", "reading", "tutor",
                "reports", "studio").contains(item.section())).toList());
        model.addAttribute("canManageGroups", account.role.managesGroups());
        model.addAttribute("displayName", accounts.name(account));
        return account;
    }

    public static long id(Principal principal) { return Long.parseLong(principal.getName()); }
}
