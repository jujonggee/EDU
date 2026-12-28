package kr.edu.common;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

@Component
public class Records {
    private final JdbcClient db;
    private final Crypto crypto;

    Records(JdbcClient db, Crypto crypto) {
        this.db = db;
        this.crypto = crypto;
    }

    public long insert(String sql, Object... values) {
        var holder = new GeneratedKeyHolder();
        db.sql(sql).params(Arrays.asList(values)).update(holder, "id");
        return java.util.Objects.requireNonNull(holder.getKey()).longValue();
    }

    public int write(String sql, Object... values) {
        return db.sql(sql).params(Arrays.asList(values)).update();
    }

    public static void requireAffected(int count) {
        if (count == 0) {
            throw Input.missing();
        }
    }

    public Map<String, Object> one(String sql, Object... values) {
        var rows = list(sql, values);
        if (rows.size() != 1) {
            throw Input.missing();
        }
        return rows.get(0);
    }

    public List<Map<String, Object>> list(String sql, Object... values) {
        return db.sql(sql).params(Arrays.asList(values)).query().listOfRows();
    }

    public String enc(String field, String value) {
        return crypto.encrypt(field, value);
    }

    public Map<String, Object> reveal(Map<String, Object> row, String... fields) {
        for (String field : fields) {
            row.put(field, crypto.decrypt(field, (String) row.remove(field + "_cipher")));
        }
        return row;
    }

    public static long number(Map<String, Object> row, String field) {
        return ((Number) row.get(field)).longValue();
    }

    public static LocalDate date(Map<String, Object> row, String field) {
        Object value = row.get(field);
        return value instanceof Date sqlDate ? sqlDate.toLocalDate() : (LocalDate) value;
    }

    public static LocalDateTime dateTime(Map<String, Object> row, String field) {
        Object value = row.get(field);
        return value instanceof Timestamp stamp ? stamp.toLocalDateTime() : (LocalDateTime) value;
    }
}
