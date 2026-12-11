"use client";

import { useEffect, useRef, useState } from "react";
import type { Room } from "livekit-client";
import { teacherApi } from "@/lib/api/teacher";
import type { ConsultationChannel, ConsultationVideo } from "@/lib/api/types";
import { ApiError } from "@/lib/api/errors";
import { Button } from "@/components/ui/button";
import { Banner } from "@/components/ui/states";

/** True when a service includes a video call (TT-048). */
export function isVideoChannel(channel?: ConsultationChannel | null): boolean {
  return channel === "VIDEO_CALL" || channel === "BOTH";
}

/** Indonesian text for a failed video start (pure; unit-tested). */
export function videoErrorText(e: unknown): string {
  const code = e instanceof ApiError ? e.code : undefined;
  switch (code) {
    case "VIDEO_NOT_CONFIGURED":
      return "Video call belum tersedia di server ini. Gunakan chat di bawah.";
    case "VIDEO_UNAVAILABLE":
      return "Server video call sedang tidak bisa dihubungi. Coba lagi sebentar lagi.";
    case "VIDEO_NOT_AVAILABLE":
      return "Jadwal ini konsultasi Chat, bukan Video Call.";
    case "SESSION_ENDED":
      return "Sesi sudah berakhir.";
    default:
      return "Video call gagal tersambung. Periksa izin kamera dan mikrofon, lalu coba lagi.";
  }
}

type Phase = "idle" | "connecting" | "connected";

/**
 * In-app video call of an ACTIVE consultation session (TT-048, ADR 0025). The LiveKit token is fetched from
 * the backend for this session only and kept in memory; there is no link to share. Unmounting (session
 * ended, page left or hidden, which also ends the session) disconnects the call. Nothing is recorded.
 */
export function VideoCallPanel({
  sessionId,
  parentName,
  fetchVideo = teacherApi.video,
}: {
  sessionId: string;
  parentName: string;
  /** Test seam; defaults to the BFF API. */
  fetchVideo?: (sid: string) => Promise<ConsultationVideo>;
}) {
  const [phase, setPhase] = useState<Phase>("idle");
  const [error, setError] = useState<string>();
  const [remoteOn, setRemoteOn] = useState(false);
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(true);
  const room = useRef<Room | null>(null);
  const remoteEl = useRef<HTMLDivElement>(null);
  const localEl = useRef<HTMLDivElement>(null);

  const hangUp = () => {
    room.current?.disconnect();
    room.current = null;
    remoteEl.current?.replaceChildren();
    localEl.current?.replaceChildren();
    setRemoteOn(false);
    setPhase("idle");
  };

  useEffect(() => () => {
    room.current?.disconnect();
    room.current = null;
  }, []);

  const start = async () => {
    setError(undefined);
    setPhase("connecting");
    try {
      const v = await fetchVideo(sessionId);
      const { Room, RoomEvent, Track } = await import("livekit-client");
      const r = new Room({ adaptiveStream: true, dynacast: true });
      r.on(RoomEvent.TrackSubscribed, (track) => {
        if (track.kind === Track.Kind.Video) {
          remoteEl.current?.replaceChildren(track.attach());
          setRemoteOn(true);
        } else if (track.kind === Track.Kind.Audio) {
          const el = track.attach();
          el.hidden = true;
          remoteEl.current?.parentElement?.appendChild(el);
        }
      });
      r.on(RoomEvent.TrackUnsubscribed, (track) => {
        track.detach().forEach((el) => el.remove());
        if (track.kind === Track.Kind.Video) setRemoteOn(false);
      });
      r.on(RoomEvent.Disconnected, () => {
        room.current = null;
        setRemoteOn(false);
        setPhase("idle");
      });
      room.current = r;
      await r.connect(v.url, v.token);
      await r.localParticipant.enableCameraAndMicrophone();
      const cam = r.localParticipant.getTrackPublication(Track.Source.Camera)?.track;
      if (cam) localEl.current?.replaceChildren(cam.attach());
      setMicOn(true);
      setCamOn(true);
      setPhase("connected");
    } catch (e) {
      room.current?.disconnect();
      room.current = null;
      setPhase("idle");
      setError(videoErrorText(e));
    }
  };

  const toggleMic = async () => {
    const r = room.current;
    if (!r) return;
    await r.localParticipant.setMicrophoneEnabled(!micOn);
    setMicOn(!micOn);
  };

  const toggleCam = async () => {
    const r = room.current;
    if (!r) return;
    const on = !camOn;
    await r.localParticipant.setCameraEnabled(on);
    if (on) {
      const { Track } = await import("livekit-client");
      const cam = r.localParticipant.getTrackPublication(Track.Source.Camera)?.track;
      if (cam) localEl.current?.replaceChildren(cam.attach());
    } else {
      localEl.current?.replaceChildren();
    }
    setCamOn(on);
  };

  return (
    <section aria-label="Video call" className="space-y-2 rounded-md border border-border bg-surface-variant/40 p-3">
      <div
        className={`relative aspect-video w-full overflow-hidden rounded-md bg-on-surface ${phase === "connected" ? "" : "hidden"}`}
        aria-label={`Video ${parentName}`}
      >
        <div ref={remoteEl} className="h-full w-full [&>video]:h-full [&>video]:w-full [&>video]:object-cover" />
        {!remoteOn ? (
          <p className="absolute inset-0 flex items-center justify-center p-4 text-center text-sm text-inverse-on-surface">Menunggu {parentName} bergabung…</p>
        ) : null}
        <div
          ref={localEl}
          aria-label="Video kamu"
          className="absolute bottom-2 right-2 h-24 w-32 overflow-hidden rounded-md border border-surface bg-on-surface [&>video]:h-full [&>video]:w-full [&>video]:-scale-x-100 [&>video]:object-cover"
        />
      </div>
      {phase === "connected" ? (
        <div className="flex flex-wrap gap-2">
          <Button variant="secondary" onClick={() => void toggleMic()}>
            {micOn ? "Matikan mik" : "Nyalakan mik"}
          </Button>
          <Button variant="secondary" onClick={() => void toggleCam()}>
            {camOn ? "Matikan kamera" : "Nyalakan kamera"}
          </Button>
          <Button variant="destructive" onClick={hangUp}>
            Tutup video call
          </Button>
        </div>
      ) : (
        <>
          <p className="text-sm text-muted">
            Video call berlangsung di dalam TemanTumbuh dan hanya bisa diikuti kamu dan orang tua di jadwal ini. Tidak ada tautan yang bisa dibagikan dan
            tidak ada yang direkam.
          </p>
          <div>
            <Button icon="video" loading={phase === "connecting"} onClick={() => void start()}>
              Mulai video call
            </Button>
          </div>
        </>
      )}
      {error ? <Banner tone="warning">{error}</Banner> : null}
    </section>
  );
}
