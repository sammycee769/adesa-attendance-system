export type Notice = {
  id: string;
  type: string;
  title: string;
  message: string;
  priority: string;
  destination: string;
  created_at: string;
  read_at: string | null;
};
export type Preferences = {
  sound: boolean;
  volume: number;
  desktop: boolean;
  email: boolean;
  mute_nonessential: boolean;
  disabled_categories: string[];
};
export const categories = [
  "GENERAL",
  "RECRUITMENT",
  "APPROVAL",
  "ALERT",
  "PAYMENT",
  "CONTRACT",
  "ATTENDANCE",
  "ASSET",
];
let audio: AudioContext | null = null;
export function unlockSounds() {
  audio ??= new AudioContext();
  void audio.resume();
}
export function playSound(type: string, volume: number) {
  if (!audio || audio.state !== "running" || volume <= 0) return;
  const pitches =
    type === "RECRUITMENT"
      ? [660, 880]
      : type === "APPROVAL"
        ? [523, 659]
        : type === "ALERT"
          ? [880, 660, 880]
          : [587, 784];
  pitches.forEach((pitch, index) => {
    const start = audio!.currentTime + index * 0.13;
    const tone = audio!.createOscillator(),
      gain = audio!.createGain();
    tone.type = "sine";
    tone.frequency.value = pitch;
    gain.gain.setValueAtTime(0, start);
    gain.gain.linearRampToValueAtTime(
      Math.min(0.15, volume * 0.15),
      start + 0.012,
    );
    gain.gain.exponentialRampToValueAtTime(0.001, start + 0.12);
    tone.connect(gain).connect(audio!.destination);
    tone.start(start);
    tone.stop(start + 0.13);
  });
}
/** IndexedDB's unique primary key is atomic across tabs; no notification content is stored. */
export async function claimNotice(id: string): Promise<boolean> {
  return new Promise((resolve) => {
    if (!("indexedDB" in window)) {
      resolve(false);
      return;
    }
    const request = indexedDB.open("adesa-notification-playback", 1);
    request.onupgradeneeded = () => request.result.createObjectStore("played");
    request.onerror = () => resolve(false);
    request.onsuccess = () => {
      const db = request.result;
      const transaction = db.transaction("played", "readwrite");
      const add = transaction.objectStore("played").add(Date.now(), id);
      let won = false;
      add.onsuccess = () => {
        won = true;
      };
      transaction.oncomplete = () => {
        db.close();
        resolve(won);
      };
      transaction.onabort = () => {
        db.close();
        resolve(false);
      };
    };
  });
}
export function safeDestination(value: string) {
  return value.startsWith("/") &&
    !value.startsWith("//") &&
    !value.includes("\\")
    ? value
    : "/notifications";
}
