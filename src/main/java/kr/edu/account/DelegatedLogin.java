package kr.edu.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import java.util.Optional;
import kr.edu.account.AccountService.Delegation;
import kr.edu.account.AccountService.SignedIn;
import kr.edu.account.ActivityRoutes.Section;
import kr.edu.account.MenuAccess.Menu;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

@Controller
class DelegatedLogin {
    static final String RETURN_PATH = "/account/delegation/return";
    private final AccountService accounts;
    private final MenuAccess menus;
    private final UserActivity audit;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    DelegatedLogin(AccountService accounts, MenuAccess menus, UserActivity audit) {
        this.accounts = accounts;
        this.menus = menus;
        this.audit = audit;
    }

    @PostMapping("/admin/accounts/{id}/act-as")
    String start(Principal principal, @PathVariable long id, HttpServletRequest request, HttpServletResponse response) {
        if (!(principal instanceof Authentication auth) || !(auth.getPrincipal() instanceof SignedIn admin)
                || admin.role != Account.Role.ADMIN || admin.delegation != null || AccountView.id(principal) == id) {
            throw forbidden();
        }
        var delegation = new Delegation(AccountView.id(principal), admin.version);
        authorizedAdmin(accounts, menus, delegation).orElseThrow(DelegatedLogin::forbidden);
        var target = accounts.find(id).filter(Account::enabled).orElseThrow(DelegatedLogin::forbidden);
        audit.delegated(delegation.adminId(), id, Section.ACCOUNTS, "대리 접속 시작", null);
        switchSession(request, response, new SignedIn(target, delegation));
        return "redirect:/";
    }

    @PostMapping(RETURN_PATH)
    String resume(Principal principal, HttpServletRequest request, HttpServletResponse response) {
        Delegation delegation = delegation(principal);
        if (delegation == null) throw forbidden();
        var admin = authorizedAdmin(accounts, menus, delegation).orElseThrow(DelegatedLogin::forbidden);
        audit.delegated(admin.id(), AccountView.id(principal), Section.ACCOUNTS, "관리자로 복귀", null);
        switchSession(request, response, new SignedIn(admin));
        return "redirect:/admin/accounts";
    }

    static Delegation delegation(Principal principal) {
        return principal instanceof Authentication auth && auth.getPrincipal() instanceof SignedIn user ? user.delegation : null;
    }

    static Optional<Account> authorizedAdmin(AccountService accounts, MenuAccess menus, Delegation delegation) {
        return accounts.find(delegation.adminId())
            .filter(admin -> admin.enabled && admin.role == Account.Role.ADMIN && admin.authVersion == delegation.adminVersion())
            .filter(admin -> menus.allows(admin.id(), admin.role, Menu.ACCOUNTS));
    }

    private void switchSession(HttpServletRequest request, HttpServletResponse response, SignedIn user) {
        user.eraseCredentials();
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    private static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "이 계정으로 전환할 권한이 없습니다.");
    }
}
