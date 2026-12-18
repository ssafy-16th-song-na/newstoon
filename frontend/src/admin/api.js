const errors = {
  FEED_ONLY: "피드 모의 서버입니다. 관리자 작업에는 pnpm dev를 사용해 주세요.",
  ADMIN_LOGIN_FAILED: "관리자 계정의 이메일과 비밀번호를 확인해 주세요.",
  TOO_MANY_ATTEMPTS: "로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요.",
  INVALID_PARAMETER: "입력한 값이나 실행 ID를 확인해 주세요.",
  NOTICE_NOT_FOUND: "공지를 찾을 수 없습니다. 목록을 다시 확인해 주세요.",
  MEMBER_NOT_FOUND: "회원을 찾을 수 없습니다. 목록을 새로고침해 주세요.",
  ADMIN_PROTECTED: "관리자 계정은 이용 상태를 변경할 수 없습니다.",
  EXECUTION_NOT_FOUND: "실행 이력을 찾을 수 없습니다.",
  NOT_RETRYABLE: "이미 결과가 수신됐거나 재실행할 수 없는 작업입니다.",
  REVIEW_REQUIRED: "공급자 수신 기록을 확인해 주세요.",
  CONFIRMATION_MISMATCH: "전송 상태가 변경됐습니다. 실행 상세를 다시 확인해 주세요.",
  MODE_MISMATCH: "원래 실행 모드를 확인해 주세요.",
  KEY_CONFLICT: "다른 요청에 사용한 키입니다. 실행 내역을 확인해 주세요.",
};

export function adminApi(path, body, key) {
  return adminRequest(path, body ? "POST" : "GET", body, key);
}

export function adminPatch(path, body) {
  return adminRequest(path, "PATCH", body);
}

export async function adminRequest(path, method, body, key) {
  const headers = { "X-NewsToon-Admin": "1" };
  if (body) headers["Content-Type"] = "application/json";
  if (key) headers["Idempotency-Key"] = key;
  let response;
  let data;
  try {
    response = await fetch(path, {
      method, headers, body: JSON.stringify(body),
      signal: AbortSignal.timeout(15000), redirect: "error",
    });
    if (response.status === 204) return;
    data = await response.json();
  } catch {
    throw new Error("서버 연결을 확인한 뒤 다시 시도해 주세요.");
  }
  if (response.ok) return data;
  let message = errors[data.code] ?? (response.status >= 500
    ? "Spring Boot 서버에 연결할 수 없습니다."
    : "요청을 처리할 수 없습니다. 다시 확인해 주세요.");
  if (data.code === "INVALID_PARAMETER") {
    if (path.startsWith("/api/admin/notices")) message = "공지 입력 내용이나 검색 조건을 확인해 주세요.";
    else if (data.field === "q") message = "검색어는 제어 문자 없이 254자까지 입력해 주세요.";
  }
  throw Object.assign(new Error(message), {
    status: response.status, code: data.code, executionId: data.executionId,
  });
}
