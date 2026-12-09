# App Store 배포 전 후속 과제

> [API 명세](API.md)와 별도로 정책·구현을 준비해야 하는 항목이다.

이번 계약은 계정 삭제, 댓글 신고, 사용자 차단의 클라이언트 API만 정의한다. 다음 항목은 이번
API 계약에서 확정하지 않으며 App Store 배포 전에 별도 정책과 구현으로 준비한다.

- 부적절한 댓글이 게시되는 것을 막는 콘텐츠 필터링
- 사용자가 운영자에게 연락할 수 있는 공개 연락처
- 접수된 신고의 심사 기준, 적시 대응, 위반 댓글 제거와 사용자 제재 절차

계정 삭제 시 데이터를 즉시 제거하는 현재 계약의 법적 적합성과 삭제 대신 보존·익명화할 수 있는
범위는 일정 여유가 생기면 재검토한다. 후속 검토 전까지는 [API 명세](API.md#계정-삭제)의 즉시 삭제 계약을 따른다.

참고:

- [Apple App Review Guidelines 1.2 — User-Generated Content](https://developer.apple.com/app-store/review/guidelines/)
- [Apple — Offering account deletion in your app](https://developer.apple.com/support/offering-account-deletion-in-your-app/)
