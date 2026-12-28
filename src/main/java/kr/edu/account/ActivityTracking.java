package kr.edu.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.StringJoiner;
import kr.edu.account.ActivityRoutes.Route;
import kr.edu.account.ActivityRoutes.Section;
import kr.edu.account.ActivityRoutes.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class ActivityTracking implements WebMvcConfigurer {
    private static final Logger log = LoggerFactory.getLogger(ActivityTracking.class);
    private static final String EVENT = ActivityTracking.class.getName() + ".event";
    private static final String TARGET = ActivityTracking.class.getName() + ".target";
    private static final String NO_CHANGE = ActivityTracking.class.getName() + ".noChange";
    private final UserActivity activity;

    ActivityTracking(UserActivity activity) {
        this.activity = activity;
    }

    public static void target(HttpServletRequest request, String label, long id) {
        request.setAttribute(TARGET, label + " #" + id);
    }

    public static void noChange(HttpServletRequest request) {
        request.setAttribute(NO_CHANGE, Boolean.TRUE);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                var principal = request.getUserPrincipal();
                var delegation = DelegatedLogin.delegation(principal);
                if (delegation == null || !(handler instanceof HandlerMethod)
                        || request.getDispatcherType() != jakarta.servlet.DispatcherType.REQUEST) return true;
                String path = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                if (DelegatedLogin.RETURN_PATH.equals(path)) return true;
                Route route = ActivityRoutes.find(request.getMethod(), path);
                String action = route == null ? request.getMethod() + " " + path : route.label();
                try {
                    activity.delegated(delegation.adminId(), AccountView.id(principal),
                        route == null ? Section.ACCOUNTS : route.section(), "대리 요청 · " + action,
                        route == null ? null : targetLabel(request, route, pathValues(request)));
                } catch (DataAccessException failure) {
                    log.error("대리 접속 감사 이력 저장 실패 (관리자 #{}, 작업 {})", delegation.adminId(), action, failure);
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "대리 접속 감사 이력을 저장할 수 없습니다.");
                }
                return true;
            }

            @Override
            public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, ModelAndView view) {
                if (!(request.getUserPrincipal() instanceof Authentication auth)
                        || !(auth.getPrincipal() instanceof AccountService.SignedIn actor) || actor.delegation != null) return;
                String path = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                Route route = ActivityRoutes.find(request.getMethod(), path);
                if (route == null) return;

                String viewName = view == null ? null : view.getViewName();
                boolean redirect = viewName != null && viewName.startsWith("redirect:");
                if (route.type() == Type.CHANGE && view != null && !redirect) return;
                Map<String, String> ids = pathValues(request);
                String label = route.label();
                Section section = route.section();
                Type type = Boolean.TRUE.equals(request.getAttribute(NO_CHANGE)) ? Type.FEATURE : route.type();
                request.setAttribute(EVENT, new Event(Long.parseLong(actor.getUsername()), section, type,
                    label, type == Type.CHANGE ? targetLabel(request, route, ids) : null));
            }

            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception failure) {
                int status = response.getStatus();
                if (failure != null || status < 200 || status >= 400 || status == 304
                        || !(request.getAttribute(EVENT) instanceof Event event)) return;
                try {
                    activity.record(event.actor(), event.section(), event.type(), event.label(), event.target());
                } catch (DataAccessException ex) {
                    log.error("사용자 활동 저장 실패 (사용자 #{}, 메뉴 {}, 작업 {})", event.actor(), event.section(), event.label(), ex);
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> pathValues(HttpServletRequest request) {
        var values = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        return values == null ? Map.of() : values;
    }

    private static String targetLabel(HttpServletRequest request, Route route, Map<String, String> pathValues) {
        if (request.getAttribute(TARGET) instanceof String target) return target;
        var result = new StringJoiner(" · ");
        if (!route.targets().isEmpty()) {
            for (String field : route.targets().split(" ")) {
                String[] parts = field.split(":");
                String value = pathValues.get(parts[1]);
                if ("menu".equals(parts[1]) && value != null) {
                    for (var menu : MenuAccess.Menu.values()) {
                        if (menu.name().equals(value)) result.add(menu.label());
                    }
                    continue;
                }
                if (route.section() == Section.MENUS && "item".equals(parts[1]) && value != null) {
                    for (var item : MenuAccess.Navigation.values()) {
                        if (item.name().equals(value)) result.add(item.label());
                    }
                    continue;
                }
                if (value == null) value = request.getParameter(parts[1]);
                if (value != null && value.strip().matches("[0-9]{1,19}")) {
                    result.add(parts[0] + " #" + value.strip());
                }
            }
        }
        return result.length() == 0 ? null : result.toString();
    }

    private record Event(long actor, Section section, Type type, String label, String target) { }
}
