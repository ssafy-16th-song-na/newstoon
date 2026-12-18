package io.newstoon.admin;

import io.newstoon.admin.MemberMapper.Member;
import io.newstoon.persistence.UserMapper.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
class MemberService {
    record Page(List<Member> items, int page, int size, long totalElements, boolean hasNext) { }

    static final class NotFound extends RuntimeException { }
    static final class AdminProtected extends RuntimeException { }

    private final MemberMapper members;

    MemberService(MemberMapper members) {
        this.members = members;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page search(String q, String role, Status status, int page, int size) {
        long offset = (long) page * size;
        long total = members.count(q, role, status);
        List<Member> items = offset >= total ? List.of() : members.list(q, role, status, size, offset);
        return new Page(items, page, size, total, offset + items.size() < total);
    }

    public Member detail(long id) {
        return members.find(id).orElseThrow(NotFound::new);
    }

    @Transactional
    public Member changeStatus(long id, Status status) {
        // 같은 회원에 대한 중복 클릭과 상반된 요청을 직렬화한다. 상태를 실제로 바꿀 때만 토큰을 무효화한다.
        var current = members.lock(id).orElseThrow(NotFound::new);
        if (!"USER".equals(current.role())) throw new AdminProtected();
        if (current.status() == status) return current;
        if (members.changeStatus(id, status) != 1) throw new IllegalStateException("회원 상태 변경 실패");
        return detail(id);
    }
}
