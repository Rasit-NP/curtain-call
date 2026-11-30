package com.curtaincall.seatevent.application;

/** 좌석 알림 연결 하나(SSE 응답)에 쓰는 곳. 웹 계층이 구현한다(api.EmitterSink). */
public interface SeatEventSink {

    /** SSE 한 덩어리(주석 줄이나 이벤트, 끝의 빈 줄까지)를 쓴다. 쓰기에 실패하면(화면이 닫힘) false. */
    boolean send(String frame);

    /** 서버가 연결을 닫는다(started를 보낸 뒤, 서버가 멈출 때). 이미 닫혔으면 아무것도 하지 않는다. */
    void close();
}
