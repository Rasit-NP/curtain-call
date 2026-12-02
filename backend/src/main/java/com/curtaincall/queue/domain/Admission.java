package com.curtaincall.queue.domain;

/** 선점의 입장 확인 결과(R13, spec 6.4의 6·7번). 확인할 때 읽은 시각으로 한 번 판정한다. */
public enum Admission {
    /** 유효한 입장이 있다. 선점을 처리한다. */
    ADMITTED,
    /** 입장하지 않음: 줄을 서지 않았거나, 기다리는 중이거나, 나갔거나 반납함. 409 ADMISSION_REQUIRED. */
    NOT_ADMITTED,
    /** 입장이 5분으로 끝남(끝난 입장). 409 ADMISSION_EXPIRED. */
    EXPIRED
}
