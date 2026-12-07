/**
 * 직원 화면의 카메라(spec 7.14, 결정 0721의 1번). 뒤 카메라를 열고, 끌 때 트랙을 모두 멈춘다.
 * 보안 출처(HTTPS, localhost)가 아니면 navigator.mediaDevices가 없어 열지 못한다. 그때도 거절·카메라 없음처럼 예외를 던진다.
 */
export async function openRearCamera(): Promise<MediaStream> {
  const devices = navigator.mediaDevices as MediaDevices | undefined;
  if (devices === undefined || typeof devices.getUserMedia !== 'function') {
    throw new Error('카메라를 열 수 없는 환경입니다');
  }
  return devices.getUserMedia({ video: { facingMode: 'environment' }, audio: false });
}

/** 스트림의 트랙을 모두 멈춘다(카메라 표시등이 꺼진다). */
export function stopCamera(stream: MediaStream): void {
  for (const track of stream.getTracks()) track.stop();
}
