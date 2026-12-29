INSERT INTO tb_menu_setting(menu, enabled)
SELECT split.new_menu, setting.enabled
FROM tb_menu_setting setting
JOIN (
    SELECT 'LEARN' AS old_menu, 'READING' AS new_menu
    UNION ALL SELECT 'LEARN', 'TEXTBOOKS'
    UNION ALL SELECT 'ACCOUNTS', 'GUARDIANS'
) split ON split.old_menu = setting.menu;

INSERT INTO tb_account_menu(account_id, menu, allowed)
SELECT permission.account_id, split.new_menu, permission.allowed
FROM tb_account_menu permission
JOIN (
    SELECT 'LEARN' AS old_menu, 'READING' AS new_menu
    UNION ALL SELECT 'LEARN', 'TEXTBOOKS'
    UNION ALL SELECT 'ACCOUNTS', 'GUARDIANS'
) split ON split.old_menu = permission.menu;

INSERT INTO tb_permission_bundle_menu(bundle_id, menu)
SELECT permission.bundle_id, split.new_menu
FROM tb_permission_bundle_menu permission
CROSS JOIN (
    SELECT 'READING' AS new_menu UNION ALL SELECT 'TEXTBOOKS'
) split
WHERE permission.menu = 'LEARN';
