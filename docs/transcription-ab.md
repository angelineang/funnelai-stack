# Voice transcription A/B: OpenAI gpt-transcribe vs Speechmatics Melia 1

Default today: **OpenAI gpt-transcribe** (migrated from whisper-1, which shuts
down 26 Feb 2027). Speechmatics Melia 1 is integrated but **off** until this
A/B produces evidence. Never use customer audio for the A/B — synthetic or
team-recorded test clips only.

## Enable Speechmatics (server .env only, never chat/portal)

```
SPEECHMATICS_API_KEY=<key from Speechmatics portal>
SPEECHMATICS_ENABLED=true
# optional: SPEECHMATICS_BASE_URL=https://eu1.asr.api.speechmatics.com
# optional: SPEECHMATICS_MODEL=melia-1
```

Training opt-in must stay **OFF** in the Speechmatics account (the discounted
rate is not taken). With the flag on, voice notes try Melia 1 first and fall
back to OpenAI on any failure; per-company counters (calls, failures, audio
bytes, average latency per provider) appear in voice settings as
`transcriptionUsage`.

## Test clips (record each once, same file to both providers)

| # | Language | Script |
|---|----------|--------|
| 1 | Bahasa Malaysia | "Saya nak tempah rawatan muka hari Sabtu pukul tiga petang, boleh tak?" |
| 2 | English | "Hi, do you have any slots for a facial this Saturday afternoon?" |
| 3 | 中文 | "你好，我想预约这个星期六下午三点的护理，还有位吗？" |
| 4 | Manglish | "Hello, I want book facial lah, Saturday 3pm got slot or not? Berapa harga?" |
| 5 | BM + numbers | "Harga pakej tu seribu dua ratus ringgit, deposit berapa kena bayar dulu?" |
| 6 | EN + names | "This is Mei Ling, my appointment with Dr. Tan is tomorrow at ten thirty." |

Record as WhatsApp-style voice notes (ogg/opus) plus one mp3 and one m4a
variant of clip 1 for format coverage. Keep clips 5–15 seconds.

## Score each provider per clip

- **Accuracy:** word error rate vs the script (character error rate for 中文).
  Note language flips (BM heard as Indonesian/English) separately — that was
  the known whisper-1 failure.
- **Latency:** wall-clock seconds from submit to transcript.
- **Cost:** OpenAI per-minute list price for gpt-transcribe vs Speechmatics
  Melia 1 US$0.24/audio hour with training OFF; convert at the day's rate and
  record both in RM per 100 voice notes of average length.
- **Failures:** empty transcript, wrong language, timeout, format rejected.

## Decision rule

Make Speechmatics the default only if it beats or matches gpt-transcribe on
BM + Manglish accuracy without worse latency, at equal or lower cost per
100 notes. Otherwise keep OpenAI default and leave Speechmatics off.
Record the table and decision here with the date and clip set used.
