# 아빠니아 APANIA

초·중등 학습 프로젝트입니다. RentalManager와 같은 Spring Boot, Thymeleaf, Spring Security, JPA/JdbcClient, Flyway 구조에 맞춰 구성했습니다. 로그인, 사용자·그룹 관리, 메뉴 순서와 권한 묶음, 수정 이력, 기능 이용 현황은 기존 화면과 처리 방식을 바탕으로 합니다.

## 로컬 실행

Windows PowerShell, BellSoft Liberica OpenJDK 17, MariaDB가 필요합니다. 먼저 EDU용 데이터베이스를 만들고 연결 정보와 보안 키를 아래 배포 설정에 따라 추가합니다.

```powershell
Set-Location D:\dev\workspace4\EDU
$env:JAVA_HOME = 'C:\Program Files\BellSoft\LibericaJDK-17'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\run-local.ps1
```

새 데이터베이스에 첫 관리자를 등록할 때는 실행 명령에 `-Initialize`를 추가하고 관리자 ID와 연락처, 비밀번호를 입력합니다. 앱이 시작되면 http://127.0.0.1:18093/login 에서 로그인할 수 있습니다. `.\gradlew.bat bootRun`으로 실행해도 로컬 MariaDB 연결 설정을 사용합니다. 기본 포트는 로컬 개발이 18093, Caddy를 통한 공개 서비스가 8093입니다.

## 공개 사이트에 배포

이 PC에서는 `data/deploy/my-edu.enabled`가 있을 때 Gradle `build`가 성공하면 실행 JAR을 `data/deploy`에 복사하고 `https://my-edu.duckdns.org`에 적용합니다. IntelliJ의 Gradle 창에서 **Tasks → build → build**를 실행하거나 다음 명령을 사용합니다.

```powershell
.\gradlew.bat build
```

배포할 때 공개 서버가 재시작됩니다. 이미 같은 JAR을 제공 중이면 재시작하지 않습니다. 로컬 개발은 Gradle `bootRun`으로 실행합니다.

## 사용 흐름

- 오늘의 학습에서 초등 1학년부터 고등 3학년까지 학년을 고를 수 있습니다. 학년마다 독서 두 단원, 수학 한 단원, 교과 탐구 한 단원이 있으며, 총 48개 단원과 120개 확인 문제가 있습니다.
- **사용자 관리**에서 학생의 기본 학년을 설정하면 오늘의 학습, 전과목 학습과 필독서에 처음 들어갈 때 그 학년이 선택됩니다. 학습 화면에서 다른 학년을 선택해도 학생의 기본 설정은 유지됩니다.
- 학습 화면의 디자인은 초등 1~3학년, 초등 4~6학년, 중등, 고등으로 나눕니다. 학년을 지정한 화면은 해당 학년의 디자인을, 학생의 계정 설정·코칭·리포트처럼 학년을 따로 고르지 않는 화면은 기본 학년의 디자인을 사용합니다. 로그인과 운영 화면에는 APANIA 공통 디자인을 적용합니다.
- **판본·AI 생성 관리 → 학년별 학습 영역 관리**에서 오늘의 학습에 표시할 교과를 학년별로 추가하거나 뺄 수 있습니다. 기본 단원이 없는 교과는 해당 학년의 교재 목록으로 연결되며 전과목 학습 권한이 필요합니다. 영역 설정은 오늘의 학습 화면의 구성에 적용됩니다.
- 독서 단원에는 직접 제작한 지문, 학년별 독해 전략, 객관식 확인 문제와 해설, 글쓰기·토론에 활용할 확장 질문이 있습니다. 단원별 최고 점수와 교과별 제출·정답률은 학습 리포트에서 확인할 수 있습니다.
- 관리자는 사용자 관리에서 교사, 학생, 학부모를 등록합니다. 학생이 직접 가입하면 관리자 승인 후 로그인합니다.
- 교사는 성취기준과 학습 목표를 입력해 판서와 확인 문제 초안을 만들고, 교과·출처·해설을 검수한 뒤 공개합니다. 공개 강의는 학습 메뉴가 허용된 계정에 공통으로 표시됩니다. 개인별 완료 기록과 교사 초안은 계정 단위로 관리합니다.
- 학생은 개념별 강의와 CBT를 이용합니다. CBT 정답은 정수 연산으로 계산하며, 서버에서 채점 및 중복 제출 처리를 합니다. 최근 30일의 정답률과 풀이 시간으로 추천 개념을 갱신합니다.
- 학부모는 관리자가 관계를 확인해 연결한 학생의 7일·30일 리포트를 조회합니다. 학생과 교사는 자기 학습 기록을 조회합니다.
- 코칭은 수학 단계별 힌트, 영어 역할극 질문, 논술 점검 질문을 제공합니다. 강의 읽어주기는 기기에 설치된 한국어 음성을 사용합니다.

## 운영 설정

### 학년·학기·출판사별 교재와 AI 생성

- **전과목 학습**에서 학년·학기·과목·출판사를 선택합니다. 초1~고3의 교과 공통 과정 394개와 등록된 출판사 교재 20종에 바로 열 수 있는 AI 기본 학습 자료를 제공합니다. 개념·예시를 읽고 확인 문제를 풀면 학습 리포트에 반영됩니다. 선택과목 개설 학년과 학기는 학교별로 다를 수 있습니다. 등록 교재는 [교과용도서 수정·보완 시스템](https://www.textbook.or.kr/search/searchAll.do)의 공개 서지에 연결합니다.
- **필독서**의 **바로 읽기**에는 학년별 edu 창작 자료 20편이 있습니다. 학년별 전용 본문은 [`learning/reading/editions.json`](src/main/resources/learning/reading/editions.json)에, 초등 저학년·고학년, 중등, 고등에서 공동으로 권장하는 단편은 [`learning/reading/collections`](src/main/resources/learning/reading/collections)에 둡니다. 본문을 추가할 때는 직접 제작했거나 게시 권한을 확인한 판본만 등록하고 권리 근거를 기록합니다. [`reading-pool.json`](src/main/resources/learning/reading-pool.json)은 추천 도서 서지 목록이며, [`reading-shelf.json`](src/main/resources/learning/reading-shelf.json)은 독후 활동용 미리 읽기 자료입니다.

메뉴 관리의 **역할별 권한 묶음**에서 학생·학부모·교사·관리자에 맞는 메뉴를 선택합니다. 역할 전체에 기본 적용하면 적용된 묶음에 포함된 메뉴만 열립니다. **사용자 지정 묶음**을 저장하면 해당 계정은 자신의 묶음 선택을 따릅니다. 선택을 모두 해제해 저장하면 묶음 권한도 모두 회수됩니다. **역할 설정 따르기**로 개인 묶음 제한을 해제할 수 있습니다.

전체 사용 중지와 역할 제한이 우선하며, 사용자별 **허용·차단**은 묶음보다 우선합니다. **상속**은 사용자별 설정을 지우고 적용 중인 묶음을 다시 따릅니다. 메뉴 관리 화면은 각 메뉴의 실제 권한과 적용된 설정을 함께 표시합니다. 관리자의 메뉴 관리 권한은 묶음으로 회수되지 않으며, 현재 관리자 자신의 명시적 차단은 제한됩니다. V42 적용 시 기존에 사용자 지정 묶음이나 역할 전체 기본 묶음이 있던 계정에는 묶음 기준을 적용합니다. 묶음을 사용하지 않던 계정에는 기존 역할 기본 메뉴가 적용됩니다.

기능 추가·제거 시 관련 코드와 화면·정적 리소스를 기능별 디렉터리에 두고, 메뉴 권한과 내비게이션, 다른 화면의 진입 링크, 권한에 따른 직접 URL 접근을 함께 확인합니다. 새 화면은 아빠니아 APANIA의 공통 레이아웃과 딥 네이비·라벤더 색상, 버튼 스타일을 사용합니다. AI 기능은 실제 지원하는 학습 활동과 함께 안내하고, 학생이 필요한 행동을 쉬운 문장으로 표시합니다. PC, 태블릿, 모바일에서 글자 줄바꿈, 터치 영역, 가로 넘침, 키보드 접근을 확인합니다. 새 서비스 테이블은 `tb_`로 시작하며, 이미 적용한 Flyway 마이그레이션을 수정하는 대신 새 버전을 추가합니다. 기존 운영 DB를 올릴 때 V39는 학습 테이블을 이름 변경하므로 배포 전에 DB를 백업하고, 구버전 서버를 종료한 뒤 새 버전을 기동합니다.
- 같은 PC에서 [Ollama](https://docs.ollama.com/capabilities/structured-outputs)의 로컬 모델을 실행하고 앱을 시작하는 PowerShell에서 `EDU_LOCAL_AI_MODEL`에 설치된 모델명을 지정합니다. 기본 접속은 `127.0.0.1:11434`이며 `EDU_LOCAL_AI_PORT`로 포트를 바꿀 수 있습니다. 앱이 실행 중이면 설명, 예시, 확장 활동, 객관식 문항, 해설을 차례로 생성합니다. 첫 판본은 완료된 단원부터 열리고, 개정판은 모든 단원이 형식 검증을 통과하면 공개됩니다.
- 프로젝트 폴더에 로컬 AI가 준비된 Windows PC에서는 `bootRun`이 `data/local-ai/model-name.txt`를 읽고 Ollama를 자동 시작합니다. 설치된 모델과 실행 파일은 `data/local-ai`에 저장됩니다.
- 로컬 AI의 단원 생성 요청은 기본 360초까지 기다립니다. 모델에 맞춰 앱을 시작하기 전에 `EDU_LOCAL_AI_TIMEOUT_SECONDS`를 5~1800초 범위에서 설정할 수 있습니다. 시간 초과된 단원은 자동으로 재시도하며, 판본·AI 생성 관리에서 최근 시간 초과와 다음 시도 시각을 확인할 수 있습니다. 자동 시도가 소진된 단원은 **실패 단원 재시도**로 다시 대기열에 넣을 수 있습니다.
- 관리자는 **판본·AI 생성 관리**에서 출처를 확인한 교재 목록을 JSON 배열로 등록할 수 있습니다. 앱은 시작 15초 후와 이후 1분마다 `data/textbook-feed.json` 또는 `EDU_TEXTBOOK_FEED`에 지정한 파일을 확인합니다. 관리 화면의 **판본 목록 다시 확인**으로 바로 읽을 수 있습니다. 출판사에서 제공한 서지와 학습 범위를 파일에 반영해야 새 판본이 등록됩니다. 기존 `seriesKey`를 유지하고 `revision`을 올리면 새 판본이 생성됩니다. 개정판을 준비하는 동안 기존 판본과 풀이 기록을 계속 이용할 수 있습니다.
- `grade`는 초1부터 고3까지 1~12, `semester`는 1 또는 2입니다. `subject`에는 `READING`, `MATH`, `KOREAN`, `ENGLISH`, `SCIENCE`, `SOCIAL`, `ETHICS`, `HISTORY`, `INTEGRATED`, `TECHNOLOGY`, `COMPUTING`, `PHYSICAL`, `MUSIC`, `ART`, `FOREIGN`, `CLASSICS`, `LIBERAL`, `CAREER`, `VOCATIONAL`을 사용할 수 있습니다. `course`로 해당 출판사의 세부 과목명을 등록합니다. 실제 등록 형식은 [초기 교재 목록](src/main/resources/learning/textbook-starter.json)에 있습니다.

### 데이터베이스와 보안

독립 MariaDB 데이터베이스와 전용 계정을 만든 뒤 `config/database.properties`의 `spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password`에 설정합니다. 파일을 사용하지 않는 배포에서는 `EDU_DB_URL`, `EDU_DB_USER`, `EDU_DB_PASSWORD`로 주입할 수 있습니다. 초기 관리자에는 `EDU_BOOTSTRAP_LOGIN`, `EDU_BOOTSTRAP_PHONE`, `EDU_BOOTSTRAP_PASSWORD`를 한 번 설정합니다. `EDU_SECURITY_DATA_KEY`와 `EDU_SECURITY_LOOKUP_KEY`, 또는 `config/edu-security.properties`의 `edu.security.data-key`와 `edu.security.lookup-key`에는 서로 다른 Base64 32바이트 키를 사용합니다. DB를 백업할 때 해당 키를 보존하고 계정이 초기화되면 초기 관리자 설정을 제거합니다.

운영 기본값은 HTTPS와 보안 세션 쿠키를 요구합니다. 내장 TLS를 사용하는 경우 `SERVER_SSL_ENABLED`, `SERVER_SSL_KEY_STORE`, `SERVER_SSL_KEY_STORE_PASSWORD`와 서비스 바인딩을 설정합니다. 문자 계정 복구는 `EDU_ALIGO_KEY`, `EDU_ALIGO_USER_ID`, `EDU_ALIGO_SENDER`를 넣었을 때 로그인 화면에 표시됩니다.

### 홈 화면 추가와 패스키

- 로그인 화면이나 계정 설정에서 **홈 화면에 추가**를 열면 설치 방법을 볼 수 있습니다. iPhone·iPad는 Safari 공유 메뉴에서, Android는 Chrome 메뉴에서 추가합니다. 홈 화면의 아빠니아 아이콘은 웹 앱을 실행합니다.
- 패스키를 처음 등록할 때는 비밀번호로 로그인한 뒤 **계정 설정 → 지문·패스키 로그인 → 이 기기에 등록**을 선택합니다. 기기 인증을 완료하고 나면 로그인 화면에서 **지문·패스키 로그인**을 사용할 수 있습니다. 패스키 등록과 로그인은 같은 HTTPS 도메인에서 진행합니다. HTTP IP 주소에서는 패스키를 사용할 수 없습니다.
- 운영 서버와 Caddy를 같은 PC에서 실행한다면 [Caddyfile](src/main/caddy/Caddyfile)의 도메인으로 접속하고, Spring 앱에 `caddy` 프로필을 적용합니다. 예시는 리포지터리에 들어 있는 도메인입니다. 다른 도메인을 사용하면 `APANIA_DOMAIN`과 `EDU_SECURITY_PASSKEY_ORIGIN`을 실제 주소에 맞추고, DNS와 HTTPS 인증서가 준비되어 있어야 합니다.

```powershell
# Gradle로 실행할 경우
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\run-local.ps1 -Caddy

# JAR로 실행할 경우
$env:SPRING_PROFILES_ACTIVE = 'caddy'
$env:EDU_SECURITY_PASSKEY_ORIGIN = 'https://my-edu.duckdns.org'
& "$env:JAVA_HOME\bin\java.exe" -jar .\build\libs\edu-0.1.0.jar

# Caddy 실행 터미널
$env:APANIA_DOMAIN = 'my-edu.duckdns.org'
caddy run --config .\src\main\caddy\Caddyfile --adapter caddyfile
```

기존 공개 도메인에 등록한 패스키는 해당 도메인에서 계속 사용할 수 있습니다. 공개 도메인을 바꾸면 새 주소에서 등록합니다. 내장 TLS로 직접 서비스할 경우에도 실제 공개 HTTPS 주소를 `EDU_SECURITY_PASSKEY_ORIGIN`에 넣습니다.

## 기능 범위

강의 초안, 문제 생성·채점, 학습 추천, 코칭, 리포트는 규칙 기반으로 동작합니다. 기존 무작위 수학 연습은 세 개 개념을 다루고, 학년별 단원은 독서·수학과 국어·영어·과학·사회 탐구를 다룹니다. 외부 LLM 대화와 영상 생성, 풀이 사진 분석, 실시간 음성 회화, PDF 가져오기, 알림톡 자동 발송, 구독 결제는 현재 제공하지 않습니다.
