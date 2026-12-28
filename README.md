# edu

초·중등 학습 프로젝트입니다. RentalManager와 같은 Spring Boot, Thymeleaf, Spring Security, JPA/JdbcClient, Flyway 구조에 맞춰 구성했습니다. 로그인, 사용자·그룹 관리, 메뉴 순서와 권한 묶음, 수정 이력, 기능 이용 현황은 기존 화면과 처리 방식을 바탕으로 합니다.

## 로컬 실행

Windows PowerShell과 BellSoft Liberica OpenJDK 17이 필요합니다. 로컬 실행 스크립트가 H2 데이터베이스를 사용하는 `local` 프로필을 설정합니다. 첫 빌드에서 Gradle Wrapper가 의존성을 가져옵니다.

```powershell
Set-Location C:\workspace5\edu
$env:JAVA_HOME = 'C:\Program Files\BellSoft\LibericaJDK-17'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\run-local.ps1 -Initialize
```

관리자 ID, 연락처, 12~128자 비밀번호를 입력한 뒤 브라우저에서 http://127.0.0.1:8093/login 을 엽니다. H2로 다시 실행할 때는 같은 명령에서 `-Initialize`를 뺍니다. 로컬 데이터는 `data`에 저장됩니다. 연락처 암호화 키와 계정 검색 키는 Windows 현재 사용자로 보호되므로 같은 계정으로 실행합니다. 로컬 DB를 보관할 때 키 파일도 함께 보존하세요.

`config/database.properties`에 MariaDB 연결 설정이 있으면 별도 프로필을 지정하지 않은 `.\gradlew.bat bootRun`은 해당 DB를 사용합니다. 새 MariaDB에 첫 관리자를 등록하려면 위 명령에 `-Database`를 추가해 `-Database -Initialize`로 실행합니다. 개발용 MariaDB 실행은 127.0.0.1에 바인딩됩니다.

## 사용 흐름

- 오늘의 학습에서 초등 1학년부터 고등 3학년까지 학년을 고를 수 있습니다. 학년마다 독서 두 단원, 수학 한 단원, 교과 탐구 한 단원이 있으며, 총 48개 단원과 120개 확인 문제가 있습니다.
- 독서 단원에는 직접 제작한 지문, 학년별 독해 전략, 객관식 확인 문제와 해설, 글쓰기·토론에 활용할 확장 질문이 있습니다. 단원별 최고 점수와 교과별 제출·정답률은 학습 리포트에서 확인할 수 있습니다.
- 관리자는 사용자 관리에서 교사, 학생, 학부모를 등록합니다. 학생이 직접 가입하면 관리자 승인 후 로그인합니다.
- 교사는 성취기준과 학습 목표를 입력해 판서와 확인 문제 초안을 만들고, 교과·출처·해설을 검수한 뒤 공개합니다. 공개 강의는 학습 메뉴가 허용된 계정에 공통으로 표시됩니다. 개인별 완료 기록과 교사 초안은 계정 단위로 관리합니다.
- 학생은 개념별 강의와 CBT를 이용합니다. CBT 정답은 정수 연산으로 계산하며, 서버에서 채점 및 중복 제출 처리를 합니다. 최근 30일의 정답률과 풀이 시간으로 추천 개념을 갱신합니다.
- 학부모는 관리자가 관계를 확인해 연결한 학생의 7일·30일 리포트를 조회합니다. 학생과 교사는 자기 학습 기록을 조회합니다.
- 코칭은 수학 단계별 힌트, 영어 역할극 질문, 논술 점검 질문을 제공합니다. 강의 읽어주기는 기기에 설치된 한국어 음성을 사용합니다.

## 운영 설정

### 학년·학기·출판사별 교재와 AI 생성

- **전과목 학습**에서 학년·학기·과목·출판사를 선택합니다. 초1~고3의 교과 공통 과정 394개와 등록된 출판사 교재 20종에 바로 열 수 있는 AI 기본 학습 자료를 제공합니다. 개념·예시를 읽고 확인 문제를 풀면 학습 리포트에 반영됩니다. 선택과목 개설 학년과 학기는 학교별로 다를 수 있습니다. 등록 교재는 [교과용도서 수정·보완 시스템](https://www.textbook.or.kr/search/searchAll.do)의 공개 서지에 연결합니다.
- **필독서** 메뉴에서는 학년별 추천 작품, AI로 작성한 한국어 미리 읽기, 독후 질문·해설, 심화 활동을 제공합니다. 작품별 원문 버튼은 국립중앙도서관 또는 Project Gutenberg의 소장 페이지를 엽니다.
- 같은 PC에서 [Ollama](https://docs.ollama.com/capabilities/structured-outputs)의 로컬 모델을 실행하고 앱을 시작하는 PowerShell에서 `EDU_LOCAL_AI_MODEL`에 설치된 모델명을 지정합니다. 기본 접속은 `127.0.0.1:11434`이며 `EDU_LOCAL_AI_PORT`로 포트를 바꿀 수 있습니다. 앱이 실행 중이면 설명, 예시, 확장 활동, 객관식 문항, 해설을 차례로 생성합니다. 첫 판본은 완료된 단원부터 열리고, 개정판은 모든 단원이 형식 검증을 통과하면 공개됩니다.
- 프로젝트 폴더에 로컬 AI가 준비된 Windows PC에서는 `bootRun`이 `data/local-ai/model-name.txt`를 읽고 Ollama를 자동 시작합니다. 설치된 모델과 실행 파일은 `data/local-ai`에 저장됩니다.
- 관리자는 **판본·AI 생성 관리**에서 출처를 확인한 교재 목록을 JSON 배열로 등록할 수 있습니다. 앱은 시작 15초 후와 이후 1분마다 `data/textbook-feed.json` 또는 `EDU_TEXTBOOK_FEED`에 지정한 파일을 확인합니다. 관리 화면의 **판본 목록 다시 확인**으로 바로 읽을 수 있습니다. 출판사에서 제공한 서지와 학습 범위를 파일에 반영해야 새 판본이 등록됩니다. 기존 `seriesKey`를 유지하고 `revision`을 올리면 새 판본이 생성됩니다. 개정판을 준비하는 동안 기존 판본과 풀이 기록을 계속 이용할 수 있습니다.
- `grade`는 초1부터 고3까지 1~12, `semester`는 1 또는 2입니다. `subject`에는 `READING`, `MATH`, `KOREAN`, `ENGLISH`, `SCIENCE`, `SOCIAL`, `ETHICS`, `HISTORY`, `INTEGRATED`, `TECHNOLOGY`, `COMPUTING`, `PHYSICAL`, `MUSIC`, `ART`, `FOREIGN`, `CLASSICS`, `LIBERAL`, `CAREER`, `VOCATIONAL`을 사용할 수 있습니다. `course`로 해당 출판사의 세부 과목명을 등록합니다. 실제 등록 형식은 [초기 교재 목록](src/main/resources/learning/textbook-starter.json)에 있습니다.

### 데이터베이스와 보안

독립 MariaDB 데이터베이스와 전용 계정을 만든 뒤 `config/database.properties`의 `spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password`에 설정합니다. 파일을 사용하지 않는 배포에서는 `EDU_DB_URL`, `EDU_DB_USER`, `EDU_DB_PASSWORD`로 주입할 수 있습니다. 초기 관리자에는 `EDU_BOOTSTRAP_LOGIN`, `EDU_BOOTSTRAP_PHONE`, `EDU_BOOTSTRAP_PASSWORD`를 한 번 설정합니다. `EDU_SECURITY_DATA_KEY`와 `EDU_SECURITY_LOOKUP_KEY`, 또는 `config/edu-security.properties`의 `edu.security.data-key`와 `edu.security.lookup-key`에는 서로 다른 Base64 32바이트 키를 사용합니다. DB를 백업할 때 해당 키를 보존하고 계정이 초기화되면 초기 관리자 설정을 제거합니다.

운영 기본값은 HTTPS와 보안 세션 쿠키를 요구합니다. 내장 TLS를 사용하는 경우 `SERVER_SSL_ENABLED`, `SERVER_SSL_KEY_STORE`, `SERVER_SSL_KEY_STORE_PASSWORD`와 서비스 바인딩을 설정합니다. 패스키를 사용할 경우 `EDU_SECURITY_PASSKEY_ORIGIN`에 공개 HTTPS 오리진을 설정합니다. 문자 계정 복구는 `EDU_ALIGO_KEY`, `EDU_ALIGO_USER_ID`, `EDU_ALIGO_SENDER`를 넣었을 때 로그인 화면에 표시됩니다. 운영 환경의 TLS, MariaDB, 패스키와 문자 발송은 해당 환경에서 확인해야 합니다.

## 기능 범위

강의 초안, 문제 생성·채점, 학습 추천, 코칭, 리포트는 규칙 기반으로 동작합니다. 기존 무작위 수학 연습은 세 개 개념을 다루고, 학년별 단원은 독서·수학과 국어·영어·과학·사회 탐구를 다룹니다. 외부 LLM 대화와 영상 생성, 풀이 사진 분석, 실시간 음성 회화, PDF 가져오기, 알림톡 자동 발송, 구독 결제는 현재 제공하지 않습니다.
