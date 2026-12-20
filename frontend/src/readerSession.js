export function validReaderSession(data) {
  return typeof data?.accessToken === "string" && !!data.accessToken.trim() &&
    data.tokenType === "Bearer" && Number.isSafeInteger(data.expiresIn) &&
    data.expiresIn > 0 && data.expiresIn <= 2147483 &&
    typeof data.user?.userId === "string" && /^[1-9]\d*$/.test(data.user.userId) &&
    typeof data.user.nickname === "string" && !!data.user.nickname.trim();
}

export function signupProblem(nickname, password, confirmation) {
  const size = [...nickname.trim()].length;
  if (size < 2 || size > 20 || /\p{Cc}/u.test(nickname.trim())) return "닉네임은 2~20자로 입력해 주세요.";
  if ([...password.trim()].length < 8 || new TextEncoder().encode(password).length > 72) {
    return "비밀번호는 8자 이상, UTF-8 기준 72바이트 이하로 입력해 주세요.";
  }
  return password === confirmation ? "" : "비밀번호 확인이 일치하지 않습니다.";
}

// Keep the bearer in memory only. Ignore an already queued callback after a new login.
export function sessionExpiry(expire, clock = globalThis) {
  let timer;
  let generation = 0;
  function cancel() {
    generation++;
    clock.clearTimeout(timer);
  }
  function start(seconds) {
    cancel();
    const current = generation;
    timer = clock.setTimeout(() => {
      if (current === generation) expire();
    }, seconds * 1000);
  }
  return { cancel, start };
}
