package kr.edu.account;

import static kr.edu.account.ActivityRoutes.Section.*;

import java.util.HashMap;
import java.util.Map;
import kr.edu.account.MenuAccess.Menu;

final class ActivityRoutes {
    enum Section {
        LEARN(Menu.LEARN), TUTOR(Menu.TUTOR), REPORTS(Menu.REPORTS), STUDIO(Menu.STUDIO),
        ACCOUNTS(Menu.ACCOUNTS), MENUS(Menu.MENUS), SETTINGS(Menu.SETTINGS),
        READING(Menu.READING), TEXTBOOKS(Menu.TEXTBOOKS), CURRICULUM(Menu.CURRICULUM),
        GUARDIANS(Menu.GUARDIANS), HISTORY(Menu.HISTORY), USAGE(Menu.USAGE);

        private final String label;

        Section(Menu menu) { this(menu.label()); }
        Section(String label) { this.label = label; }
        public String label() { return label; }
    }

    enum Type { VIEW, FEATURE, CHANGE, DELEGATED }

    record Route(Section section, Type type, String label, String targets) { }

    private static final Map<String, Route> ROUTES = new HashMap<>();
    static {
        view(LEARN, "/learn");
        view(TEXTBOOKS, "/learn/textbooks");
        view(READING, "/learn/reading");
        feature("GET", READING, "/learn/reading/books/{id}", "책 본문 열기");
        feature("GET", TEXTBOOKS, "/learn/textbooks/{id}", "교재 판본 열기");
        view(CURRICULUM, "/admin/curriculum");
        view(CURRICULUM, "/admin/curriculum/areas");
        change(CURRICULUM, "/admin/curriculum/areas/{grade}", "학년별 학습 영역 저장", "학년:grade");
        change(CURRICULUM, "/admin/curriculum/areas/{grade}/reset", "학년별 기본 학습 영역 복원", "학년:grade");
        change(CURRICULUM, "/admin/curriculum/import", "교재 판본 등록", "");
        change(CURRICULUM, "/admin/curriculum/retry", "AI 학습 단원 재생성 요청", "");
        change(CURRICULUM, "/admin/curriculum/sync", "교재 판본 목록 확인", "");
        view(TUTOR, "/tutor");
        view(REPORTS, "/reports");
        view(STUDIO, "/studio");
        feature("GET", LEARN, "/learn/lessons/{id}", "강의 열기");
        feature("GET", LEARN, "/learn/course/{id}", "학년별 단원 열기");
        change(LEARN, "/learn/course/{id}", "단원 확인 문제 제출", "단원:id");
        change(LEARN, "/learn/lessons/{id}/complete", "강의 학습 완료", "강의:id");
        change(LEARN, "/learn/quiz", "연습 시작", "");
        change(LEARN, "/learn/quiz/{id}", "답안 제출", "문항:id");
        feature("POST", TUTOR, "/tutor", "학습 코칭 이용");
        change(STUDIO, "/studio", "강의 초안 생성", "");
        change(STUDIO, "/studio/{id}/publish", "강의 공개", "강의:id");
        change(STUDIO, "/studio/{id}/edit", "강의 수정", "강의:id");
        change(STUDIO, "/studio/{id}/delete", "강의 삭제·공개 종료", "강의:id");
        view(GUARDIANS, "/admin/guardians");
        change(GUARDIANS, "/admin/guardians", "학부모 계정 연결", "학생:student");
        change(GUARDIANS, "/admin/guardians/remove", "학부모 계정 연결 해제", "학생:student");
        view(HISTORY, "/admin/history");
        view(USAGE, "/admin/usage");
        view(ACCOUNTS, "/admin/accounts");
        view(MENUS, "/admin/menus");
        view(SETTINGS, "/settings");

        change(ACCOUNTS, "/admin/groups", "사용자 그룹 저장", "그룹:id");
        change(ACCOUNTS, "/admin/groups/{id}/delete", "사용자 그룹 해제", "그룹:id");
        change(ACCOUNTS, "/admin/accounts", "사용자 등록", "");
        change(ACCOUNTS, "/admin/accounts/{id}", "사용자 정보 수정", "사용자:id");
        change(ACCOUNTS, "/admin/accounts/{id}/delete", "사용자 삭제", "사용자:id");
        change(ACCOUNTS, "/admin/accounts/{id}/enabled", "사용자 활성 상태 변경", "사용자:id");
        change(ACCOUNTS, "/admin/invitations", "관리자 초대 코드 발급", "");
        change(MENUS, "/admin/menus/{menu}", "전체 메뉴 설정 변경", "메뉴:menu");
        change(MENUS, "/admin/menus/order/{item}", "메뉴 순서 변경", "메뉴:item");
        change(MENUS, "/admin/menus/permission-bundles", "권한 묶음 저장", "권한묶음:id");
        change(MENUS, "/admin/menus/role-defaults/{role}", "역할 기본 메뉴 복원", "");
        change(MENUS, "/admin/menus/users/{user}/bundles", "교사 권한 묶음 변경", "사용자:user");
        change(MENUS, "/admin/menus/users/{user}/{menu}", "사용자 메뉴 권한 변경", "사용자:user 메뉴:menu");
        change(SETTINGS, "/settings/passkeys/register", "패스키 등록", "");
        change(SETTINGS, "/settings/passkeys/delete", "패스키 삭제", "");
    }

    static Route find(String method, String path) { return ROUTES.get(method + " " + path); }

    private static void view(Section section, String path) {
        ROUTES.put("GET " + path, new Route(section, Type.VIEW, section.label(), ""));
    }

    private static void feature(String method, Section section, String path, String label) {
        ROUTES.put(method + " " + path, new Route(section, Type.FEATURE, label, ""));
    }

    private static void change(Section section, String path, String label, String targets) {
        ROUTES.put("POST " + path, new Route(section, Type.CHANGE, label, targets));
    }

    private ActivityRoutes() { }
}
