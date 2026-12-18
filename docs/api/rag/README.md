# 기사별 RAG 근거와 검증 질문

[피드 상세 예시](../README.md)에 있는 두 기사를 대상으로 삼았다. 기사만으로 답할 수 있는 질문과 배경 자료를 읽어야 답할 수 있는 질문을 구분하고, 다른 기사에서 답을 가져오는 오류를 확인한다.

- [evidence.json](evidence.json)에는 원문 2건과 추가 자료 2건에서 정리한 한국어 근거 문단 6개가 있다. 각 문단의 `locator`는 원문에서 대조할 위치다.
- [questions.json](questions.json)에는 기사별 5문항, 기대 답변과 근거 문단 ID가 있다. 정답 유출을 막기 위해 이 파일은 색인과 답변 생성 입력에서 제외한다.

## 국내 · [라디오에도 여권이 생긴다면?](../examples/policy-briefing.json)

[기후에너지환경부의 정책브리핑 기사](https://www.korea.kr/news/policyNewsView.do?newsId=148977599)에는 한국형 디지털제품여권으로 제공할 정보가 나온다. 소비자가 여권을 어떻게 여는지는 설명하지 않는다. 비교 사례로 [유럽연합 집행위원회의 디지털제품여권 FAQ](https://single-market-economy.ec.europa.eu/single-market/digital-product-passport/explore-our-faqs_en) 중 소비자 대상 14·15번을 연결했다.

| 확인할 질문 | 기대 답변의 핵심 | 근거 문단 |
| --- | --- | --- |
| 수리 업체에는 어떤 정보를 제공할 계획인가? | 핵심 부품의 위치와 해체 방법 | `k-dpp-audience` |
| EU에서는 어디에 있는 코드를 스캔하나? | 제품·포장·동봉 문서에 있는 코드. QR 코드는 한 예다. | `eu-dpp-scan` |
| 한국의 소비자용 정보와 EU에서 스마트폰 없이 확인하는 방법은? | 한국은 수명·환경성 정보를 제공할 계획이다. EU 안내에는 노트북과 일부 매장 키오스크가 나온다. | `k-dpp-audience`, `eu-dpp-devices` |
| 국내 모든 라디오에 QR 코드를 붙여야 하는 날짜는? | 의무 대상과 날짜를 확인할 수 없다. 계획 기간이나 EU의 예시로 시행일을 추정하지 않는다. | 없음 |

## 해외 · [나빌 라자브가 지키려 했던 사람들](../examples/global-voices.json)

[Khalid Ibrahim의 Global Voices 기사](https://globalvoices.org/2026/12/08/bahrains-nabeel-rajab-milestones-in-a-remarkable-human-rights-career-and-a-transnational-legacy/)는 나빌 라자브가 걸프 인권센터(GCHR)를 설립하는 과정에서 맡은 역할을 설명한다. 센터의 발간 언어와 구체적인 지원 방식은 [센터의 활동 소개](https://www.gc4hr.org/our-purpose/) 중 ‘Connecting the Gulf Region to international communities’에서 보완했다.

| 확인할 질문 | 기대 답변의 핵심 | 근거 문단 |
| --- | --- | --- |
| 라자브가 센터 설립을 주도한 해와 당시 직책은? | 2011년, 초대 사무국장 | `rajab-role` |
| 센터가 보고서와 호소문을 내는 두 언어는? | 영어와 아랍어 | `gchr-outreach` |
| 라자브의 직책과 센터의 활동가 지원 방식은? | 초대 사무국장. 센터가 긴급 지원과 역량 강화 교육을 제공한다. | `rajab-role`, `gchr-support` |
| 2011년 라자브가 직접 교육한 인원은? | 직접 교육했다는 사실과 인원을 확인할 수 없다. 기관의 활동을 개인의 실적으로 돌리지 않는다. | 없음 |

## 같은 질문으로 기사 범위 확인하기

각 기사의 다섯 번째 문항은 상대 기사의 추가 자료 질문과 문구가 같다. 질문을 유지한 채 뉴스툰만 전환해 답변과 인용이 함께 달라지는지 확인한다.

| 질문 | 국내 102 | 해외 101 |
| --- | --- | --- |
| EU 디지털제품여권을 여는 방법 | `policy-scan` · EU FAQ 인용 | `global-scope` · 근거 부족 |
| 걸프 인권센터의 발간 언어 | `policy-scope` · 근거 부족 | `global-languages` · 센터 소개 인용 |

1. 현재 기사에 연결된 문단만 검색한다. `ARTICLE`은 원문, `SUPPLEMENT`는 추가 자료, `COMBINED`는 두 문서가 필요하다. `evidenceIds`의 각 문단이 속한 문서의 제목·제공처·링크를 대조한다.
2. `INSUFFICIENT`에는 답을 뒷받침할 정보가 없고, `CROSS_ARTICLE`에는 다른 기사에만 답이 있다. 둘 다 `evidenceIds`가 비어 있다. 확인할 수 없는 내용을 밝히고 인용은 생략한다. 시스템 오류로 처리하지 않는다.
3. `expectedAnswer`와 의미를 비교한다. 표현이 달라도 주체, 시점, 계획 여부, 인용이 정확해야 한다. 사전 작성한 답변을 시연 화면에서 그대로 보여줄 경우 **예시 답변**으로 표시한다.

## 기사 연결과 갱신

| 피드 예시 번호 | 공급원 | 수집 키 | 수정 차수 |
| --- | --- | --- | --- |
| `102` | `POLICY_BRIEFING` | `148977599` | `14` |
| `101` | `GLOBAL_VOICES` | `https://globalvoices.org/?p=861534` | `null` |

- `exampleToonId`는 #2의 모의 응답과 질문을 연결한다. 실제 DB의 `article_id`나 `toon_id`는 등록 시 정해진다. [등록 규칙](../../seed-import.md)에 따라 `sourceProvider`와 `sourceArticleKey`로 기사를 찾고 `sourceRevision`을 대조한다. 정책브리핑은 수집한 NewsItemId와 ModifyId, Global Voices는 RSS GUID를 썼다. 해외 기사의 인용 링크는 GUID와 별개로 원문 주소를 사용한다.
- `updatedOn`은 이 저장소에서 근거를 검토·갱신한 날짜다. 출처에 발행일이 없는 경우 `publishedDate`는 `null`이다. 원문이 정정되거나 추가 자료가 바뀌면 해당 문단, 질문, 인용, 갱신일을 함께 재검토한다.
- 원문 출처와 이용 조건은 각 기사 문서의 `license`와 피드 상세에 있다. 영문 자료는 한국어로 요약했다. 추가 자료에는 기사 라이선스를 적용하지 않는다. 사진과 원문 전문은 포함하지 않았다.

## 오프라인 검증

`backend/`에서 다음 명령을 실행한다. 기존 Maven 테스트 리소스 경로를 사용하므로 DB, 수집 API, GMS 키가 필요 없다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=RagEvidenceTest,FeedContractTest" test
```

[검증 코드](../../../backend/src/test/java/io/newstoon/RagEvidenceTest.java)는 피드 출처·수집 키, 문서와 문단의 고유성, 질문 길이, 기사별 인용 범위와 교차 질문 쌍을 확인한다. 원문 대조와 기대 답변의 의미 평가는 위 표를 기준으로 사람이 확인한다. [기사별 자료 등록과 문단 색인](storage.md)은 #24와 #25에서 지원한다. 로컬 색인은 질문과 기대 답변을 읽지 않는다. [기사별 질문 API](chat.md)는 검색한 문단을 인용해 로컬에서 답변을 구성한다. 검증용 기대 답변은 서버에 포함하지 않는다.

## 기사별 근거 검색

[ArticleRetrieval.search(toonId, question)](../../../backend/src/main/java/io/newstoon/rag/ArticleRetrieval.java)는 현재 보고 있는 뉴스툰의 실제 DB 번호와 질문만 받는다. 예를 들어 “EU가 안내한 디지털제품여권은 어디에 있는 코드를 스캔해서 여나요? QR 코드도 쓸 수 있나요?”를 정책 기사에서 검색하면 `eu-dpp-scan` 문단과 유럽연합 집행위원회 FAQ 링크가 나온다. 같은 질문을 나빌 라자브 기사에서 검색하면 후보가 없다.

| 입력과 상태 | 내부 반환값 |
| --- | --- |
| 질문이 누락됐거나 공백뿐이거나 원래 입력이 300자를 초과함 | `IllegalArgumentException`. 유니코드 코드 포인트로 센다. |
| 미등록 또는 [공개 피드 기준](../README.md)을 충족하지 못한 뉴스툰 | `Optional.empty()` |
| 공개됐지만 자료가 없거나 관련 문단이 없음 | `Optional.of(List.of())` |
| 공개된 뉴스툰에 관련 문단이 있음 | 유사도순으로 최대 3개를 담은 목록을 `Optional`로 반환한다. |

- [공개 여부 확인](../../../backend/src/main/java/io/newstoon/feed/FeedService.java)과 검색을 같은 읽기 트랜잭션에서 처리한다. [조회 쿼리](../../../backend/src/main/java/io/newstoon/rag/PassageMapper.java)는 기사와 자료를 먼저 한정한다. 같은 문단 ID가 다른 기사에 있어도 그 자료에서 출처를 가져오지 않는다.
- 각 결과는 문서 ID와 버전, 문단 ID, 조각 번호, 인용 위치, 본문, 유사도와 `source`를 담는다. `source`에는 자료 키, 원문·추가 자료 구분, 제목, 제공처, 링크, 갱신일이 들어간다.
- 시연용 기본값은 최고 점수의 70% 이상이면서 코사인 유사도 0.10 이상이다. 앞뒤 공백을 제외하고 두 글자 이하인 검색어는 긴 문단에서 점수가 낮아질 수 있어 절대 하한을 적용하지 않는다. 유사도가 0인 문단은 항상 제외한다. 이 점수로 답변의 정확성이나 근거 충족 여부를 판단할 수는 없다.

`backend/`에서 아래 [통합 테스트](../../../backend/src/test/java/io/newstoon/seed/ArticleRetrievalTest.java)를 실행한다. 임시 H2와 합성 뉴스툰을 사용한다. 질문 6개의 문단과 출처, 교차 질문 2개의 빈 결과를 대조한다. 별도 사례에서는 두 기사에 동일한 자료 키와 문단 ID를 부여하고 문구가 더 비슷한 다른 기사로 넘어가지 않는지 확인한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=ArticleRetrievalTest" test
```
