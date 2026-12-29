package kr.edu.account;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@DynamicUpdate
@Table(name = "tb_account")
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(columnDefinition = "char(64)")
    String loginKey;

    String loginCipher;
    String nameCipher;
    String phoneCipher;

    @Column(columnDefinition = "char(64)")
    String phoneKey;

    String passwordHash;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20)
    Role role;

    boolean enabled;
    long authVersion;
    Integer defaultGrade;

    protected Account() { }

    public long id() { return id; }

    public Role role() { return role; }

    public boolean enabled() { return enabled; }

    public Integer defaultGrade() { return defaultGrade; }




    public enum Role {
        OWNER("교사"), TENANT("학생"), VENDOR("학부모"), ADMIN("관리자");

        private final String label;

        Role(String label) { this.label = label; }

        public String label() { return label; }

        public boolean managesGroups() { return this == OWNER || this == ADMIN; }

        String homePath() { return this == ADMIN ? "/admin/accounts" : this == VENDOR ? "/reports" : this == OWNER ? "/studio" : "/learn"; }
    }
}
