package kr.edu.account;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByLoginKey(String loginKey);
    List<Account> findTop20ByPhoneKeyAndEnabledTrueAndRoleIn(String phoneKey, List<Account.Role> roles);
    List<Account> findAllByOrderByIdDesc();
    boolean existsByRole(Account.Role role);
}
