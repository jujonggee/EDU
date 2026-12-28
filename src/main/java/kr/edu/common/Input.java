package kr.edu.common;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record Input(Map<String, String> fields) {
    public String get(String field) {
        return fields.getOrDefault(field, "").strip();
    }

    public String text(String field, int max) {
        return bounded(get(field), max);
    }

    public String required(String field, int max) {
        String value = text(field, max);
        require(!value.isBlank(), "필수 항목을 입력해 주세요.");
        return value;
    }

    public long money(String field) {
        String value = get(field).replace(",", "");
        return value.isEmpty() ? 0 : number(value, 0, 999_999_999_999L);
    }

    public long id(String field) {
        return number(get(field), 1, Long.MAX_VALUE);
    }

    public Long optionalId(String field) {
        return get(field).isEmpty() ? null : id(field);
    }

    public int days(String field, int defaultValue, int max) {
        return get(field).isEmpty() ? defaultValue : (int) number(get(field), 0, max);
    }

    public LocalDate date(String field) {
        try {
            return LocalDate.parse(get(field));
        } catch (java.time.DateTimeException e) {
            throw bad("날짜를 확인해 주세요.");
        }
    }

    public LocalDateTime dateTime(String field) {
        try {
            return LocalDateTime.parse(get(field));
        } catch (java.time.DateTimeException e) {
            throw bad("방문 일시를 확인해 주세요.");
        }
    }

    public static long number(String value, long min, long max) {
        try {
            long number = Long.parseLong(value);
            require(number >= min && number <= max, "숫자 범위를 확인해 주세요.");
            return number;
        } catch (NumberFormatException e) {
            throw bad("숫자 형식을 확인해 주세요.");
        }
    }

    public static String bounded(String value, int max) {
        require(value.length() <= max && value.indexOf('\0') < 0, "입력 길이 또는 형식을 확인해 주세요.");
        return value;
    }

    public static String phone(String value) {
        String normalized = value.replace("-", "").replace(" ", "");
        require(normalized.matches("01[016789][0-9]{7,8}"), "휴대폰 번호를 확인해 주세요.");
        return normalized;
    }

    public static String account(String value) {
        String normalized = value.replace("-", "").replace(" ", "");
        require(normalized.matches("[0-9]{0,40}"), "계좌번호는 숫자로 입력해 주세요.");
        return normalized;
    }

    public static String normalized(String value) {
        return value.strip().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    public static void require(boolean condition, String message) {
        if (!condition) {
            throw bad(message);
        }
    }

    public static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "해당 항목을 찾을 수 없습니다.");
    }
}
