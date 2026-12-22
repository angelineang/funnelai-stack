package com.clinicbot.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Answers how to use the Antcore site. The replies are the real steps.
 * This does not call a model and does not open a customer workspace.
 * Words are matched whole, so "facebook" is not a booking. A question that
 * asks two things gets both answers.
 */
@Service
public class SiteGuideService {

    public String answer(String question) {
        String raw = question == null ? "" : question.trim();
        if (raw.length() > 400) {
            raw = raw.substring(0, 400);
        }
        String lang = language(raw);
        if (raw.isEmpty()) {
            return greeting(lang);
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        if (asksForEnglish(lower)) {
            return "I'll answer in English. Ask how to train the bot, how to sign in, or how booking works.";
        }
        List<String> tokens = tokens(lower);
        Topic first = null;
        Topic second = null;
        int firstScore = 0;
        int secondScore = 0;
        for (int i = 0; i < TOPICS.length; i++) {
            int score = TOPICS[i].score(lower, raw, tokens);
            if (score > firstScore) {
                second = first;
                secondScore = firstScore;
                first = TOPICS[i];
                firstScore = score;
            } else if (score > secondScore) {
                second = TOPICS[i];
                secondScore = score;
            }
        }
        if (first == null) {
            return fallback(lang);
        }
        String text = first.text(lang);
        if (second != null && secondScore >= 4 && asksTwoThings(lower, raw)) {
            text = text + "\n\n" + second.text(lang);
        }
        return text;
    }

    static String language(String raw) {
        if (raw == null) {
            return "en";
        }
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) {
                return "zh";
            }
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        if (asksForEnglish(lower)) {
            return "en";
        }
        if (containsAny(lower, "bagaimana", "macam mana", "di mana", "tempah", "setem", "masuk", "serahan", "laman", "latih", "muat naik", "kad ")) {
            return "ms";
        }
        return "en";
    }

    /** An English request stays English. The word "bot" alone is not Malay. */
    private static boolean asksForEnglish(String lower) {
        if (lower.contains("english")) {
            return true;
        }
        return lower.contains("malay") && (lower.contains("understand") || lower.contains("dont") || lower.contains("don't"));
    }

    private static String greeting(String lang) {
        if ("zh".equals(lang)) {
            return "我可以说明怎么用这个网站：登录、预约、印章卡、转人工，以及知识库。";
        }
        if ("ms".equals(lang)) {
            return "Saya boleh terangkan cara guna laman ini: log masuk, tempahan, kad setem, serahan, dan latih bot.";
        }
        return "I can walk you through this site: sign-in, booking, the stamp card, handover, and training the bot.";
    }

    private static String fallback(String lang) {
        if ("zh".equals(lang)) {
            return "我只说明这个网站怎么用。可以问登录、预约、印章卡、转人工、CRM，或知识库。";
        }
        if ("ms".equals(lang)) {
            return "Saya hanya terangkan cara guna laman ini. Tanya tentang log masuk, tempahan, kad setem, serahan, CRM, atau latih bot.";
        }
        return "I only explain how to use this site. Ask about sign-in, booking, the stamp card, handover, CRM, or training the bot.";
    }

    private static boolean containsAny(String hay, String... needles) {
        for (int i = 0; i < needles.length; i++) {
            if (hay.contains(needles[i])) {
                return true;
            }
        }
        return false;
    }

    /** "book and stamp" is two questions. "video and post" is one command unless a second topic also matches. */
    private static boolean asksTwoThings(String lower, String raw) {
        return lower.contains(" and ") || lower.contains(" dan ") || lower.contains(" serta ")
                || raw.contains("以及") || raw.contains("和");
    }

    private static List<String> tokens(String lower) {
        List<String> out = new ArrayList<String>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                word.append(c);
            } else if (word.length() > 0) {
                out.add(word.toString());
                word.setLength(0);
            }
        }
        if (word.length() > 0) {
            out.add(word.toString());
        }
        return out;
    }

    private static boolean cjk(String key) {
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) {
                return true;
            }
        }
        return false;
    }

    /** A distinctive word outweighs a generic one such as "password" or "appointment". */
    private static int weight(String key) {
        int bonus = key.indexOf(' ') >= 0 ? 12 : 0;
        if (isAnchor(key)) {
            bonus += 20;
        }
        return key.length() + bonus;
    }

    private static boolean isAnchor(String key) {
        return "forgot".equals(key) || "forget".equals(key) || "forgotten".equals(key)
                || "google".equals(key) || "gmail".equals(key)
                || "reminder".equals(key) || "stamp".equals(key) || "loyalty".equals(key)
                || "handover".equals(key) || "mood".equals(key) || "emotion".equals(key)
                || "dashboard".equals(key) || "latih".equals(key) || "train".equals(key);
    }

    private static boolean sameWord(String token, String word) {
        if (token.equals(word)) {
            return true;
        }
        if (word.length() < 4 || token.length() <= word.length() || !token.startsWith(word)) {
            return false;
        }
        String rest = token.substring(word.length());
        return "s".equals(rest) || "es".equals(rest) || "ed".equals(rest) || "ing".equals(rest) || "d".equals(rest);
    }

    private static boolean keyHits(String lower, String raw, List<String> tokens, String key) {
        if (cjk(key)) {
            return lower.contains(key) || raw.contains(key);
        }
        String[] words = key.toLowerCase(Locale.ROOT).split("\\s+");
        int from = 0;
        for (int w = 0; w < words.length; w++) {
            int at = -1;
            for (int i = from; i < tokens.size(); i++) {
                if (sameWord(tokens.get(i), words[w])) {
                    at = i;
                    break;
                }
            }
            if (at < 0) {
                return false;
            }
            from = at + 1;
        }
        return true;
    }

    private static final class Topic {
        private final String[] keys;
        private final String en;
        private final String ms;
        private final String zh;

        private Topic(String en, String ms, String zh, String... keys) {
            this.en = en;
            this.ms = ms;
            this.zh = zh;
            this.keys = keys;
        }

        private int score(String lower, String raw, List<String> tokens) {
            int score = 0;
            String[] kept = new String[keys.length];
            int n = 0;
            for (int i = 0; i < keys.length; i++) {
                if (!keyHits(lower, raw, tokens, keys[i])) {
                    continue;
                }
                boolean covered = false;
                for (int k = 0; k < n; k++) {
                    if (kept[k].contains(keys[i]) || keys[i].contains(kept[k])) {
                        if (keys[i].length() > kept[k].length()) {
                            score -= weight(kept[k]);
                            score += weight(keys[i]);
                            kept[k] = keys[i];
                        }
                        covered = true;
                        break;
                    }
                }
                if (!covered) {
                    kept[n++] = keys[i];
                    score += weight(keys[i]);
                }
            }
            return score;
        }

        private String text(String lang) {
            if ("zh".equals(lang)) {
                return zh;
            }
            if ("ms".equals(lang)) {
                return ms;
            }
            return en;
        }
    }

    private static final Topic[] TOPICS = new Topic[] {
            new Topic(
                    "Continue with Google is on the sign-in box, above the email field. It opens a workspace only when that Google email is already a user. A new Google address is not turned into an account. Email and password still work.",
                    "Butang Teruskan dengan Google ada di kotak log masuk, di atas e-mel. Ia hanya membuka ruang kerja jika e-mel Google itu sudah pun seorang pengguna. E-mel dan kata laluan masih boleh digunakan.",
                    "登录框里、邮箱上方有「Continue with Google」。只有这个 Google 邮箱已经是工作区用户时才能进入。新的 Google 邮箱不会自动开户。邮箱和密码仍然可用。",
                    "google", "google sign", "sso", "gmail"),
            new Topic(
                    "Forgot password is on the sign-in box, under the password field. Enter the email or username, then open the link in that email. The link lasts 30 minutes. Choose a new password of at least 8 characters and sign in again.",
                    "Lupa kata laluan ada di kotak log masuk, di bawah medan kata laluan. Masukkan e-mel atau nama pengguna, kemudian buka pautan dalam e-mel itu. Pautan itu kekal 30 minit. Pilih kata laluan baharu sekurang-kurangnya 8 aksara dan log masuk semula.",
                    "登录框里、密码下方有 Forgot password。填邮箱或用户名，然后打开邮件里的链接。链接 30 分钟内有效。设置至少 8 位的新密码后再登录。",
                    "forgot", "forget", "forgotten", "forgot my password", "reset password", "lupa", "忘记"),
            new Topic(
                    "Press Sign in. Use Continue with Google if that email is already on the workspace, or the email and password saved for the company. After that, Dashboard is the first page. The left menu opens Chatbot, CRM, Train the bot, Social Publisher, and AI Engine Hub.",
                    "Tekan Log masuk. Guna Teruskan dengan Google jika e-mel itu sudah ada dalam ruang kerja, atau e-mel dan kata laluan syarikat. Selepas itu, Papan pemuka ialah halaman pertama.",
                    "点 Sign in。如果该邮箱已是工作区用户，用 Continue with Google，否则用公司保存的邮箱和密码。进入后第一页是仪表板。",
                    "sign in", "sign-in", "login", "log in", "password", "masuk", "登录", "登入"),
            new Topic(
                    "One reminder goes out in the same chat during the 24 hours before a confirmed slot, on WhatsApp, Messenger, or Telegram. It names the appointment time. WhatsApp can still block that text when the customer has been quiet for 24 hours.",
                    "Satu peringatan dihantar dalam sembang yang sama dalam 24 jam sebelum slot yang disahkan, di WhatsApp, Messenger, atau Telegram. Ia menyebut masa temujanji. WhatsApp masih boleh sekat teks itu jika pelanggan diam selama 24 jam.",
                    "确认的预约会在开始前 24 小时内，在同一个对话里发一条提醒，走 WhatsApp、Messenger 或 Telegram。提醒里有预约时间。如果客户已经 24 小时没说话，WhatsApp 仍可能拦下这条文字。",
                    "reminder", "reminders", "remind", "appointment reminder", "peringatan", "提醒"),
            new Topic(
                    "A customer can name a day and time on WhatsApp or Messenger. Free slots are Monday to Saturday, 10:00 to 18:00, Asia/Kuala Lumpur, every 30 minutes. Sunday is closed. A free slot is confirmed and shown as a green Booked chip in Chatbot and CRM. The WhatsApp confirmation can still fail to reach the phone.",
                    "Pelanggan boleh sebut hari dan masa di WhatsApp atau Messenger. Slot kosong ialah Isnin hingga Sabtu, 10:00 hingga 18:00, Asia/Kuala Lumpur, setiap 30 minit. Ahad tutup. Slot yang kosong disahkan dan dipaparkan sebagai cip Ditempah berwarna hijau.",
                    "客户可以在 WhatsApp 或 Messenger 说出日期和时间。空档是周一到周六 10:00 到 18:00（吉隆坡时间），每 30 分钟一档。周日休息。有空档会确认，并在聊天和 CRM 显示绿色「已预约」。WhatsApp 确认消息仍可能发不到手机。",
                    "book", "booking", "slot", "appointment", "tempah", "预约", "订", "空档"),
            new Topic(
                    "In Chatbot, hand the conversation to a person. It stays with staff until someone presses Resume bot. A quiet customer does not send it back to the bot.",
                    "Dalam Chatbot, serahkan perbualan kepada seseorang. Ia kekal dengan staf sehingga Sambung semula bot ditekan. Diam pelanggan tidak memulangkan sembang kepada bot.",
                    "在 Chatbot 里把对话转给人工。对话会留在员工这边，直到有人点「恢复机器人」。客户不说话不会自动交回机器人。",
                    "handover", "hand over", "resume", "staff", "serahan", "转人工", "人工"),
            new Topic(
                    "Open CRM, choose the customer, and the stamp card is under the chat. Each collection belongs to one event, such as Rejuran with 3 stamps or a restaurant visit with 10. Add stamp on the selected collection, then Redeem when that card is full. Customers can add the card to Apple or Google Wallet from the chat link or the stamp card pop-out once Wallet is configured in Promotions (setup steps are shown there); staff scan the pass QR or type the manual code in Promotions to stamp or redeem.",
                    "Buka CRM, pilih pelanggan, dan kad setem ada di bawah sembang. Setiap koleksi milik satu acara, seperti Rejuran dengan 3 setem atau lawatan restoran dengan 10. Tambah setem pada koleksi yang dipilih, kemudian Tebus apabila kad itu penuh. Pelanggan boleh tambah kad ke Apple atau Google Wallet dari pautan sembang atau pop-out kad setem selepas Wallet disediakan di Promosi (langkah penyediaan ditunjuk di sana); kakitangan imbas QR pas atau taip kod manual di Promosi untuk setem atau tebus.",
                    "打开 CRM，选中客户，印章卡在对话下面。每个收集属于一个活动，例如 Rejuran 集 3 章，或餐厅到店集 10 章。在选中的收集上加章，满了再兑换。没有 Apple 或 Google 钱包通行证。",
                    "stamp", "loyalty", "reward", "setem", "印章", "忠诚", "集点"),
            new Topic(
                    "In CRM, Book from a call takes a caller number and what they said, including a day and time. That text can book a free slot. The site does not answer or place the phone call.",
                    "Dalam CRM, Tempah daripada panggilan menerima nombor pemanggil dan apa yang dikatakan, termasuk hari dan masa. Teks itu boleh menempah slot kosong. Laman ini tidak menjawab atau membuat panggilan.",
                    "在 CRM 里，「用通话预约」填写来电号码和对方说的话，包括日期和时间。这段文字可以订一个空档。网站不会接听或拨出电话。",
                    "phone", "call", "caller", "transcript", "panggilan", "电话", "来电"),
            new Topic(
                    "Click Train the bot in the left menu. To type it: click Save text, fill in Title, type the prices, services, or questions, then click Save text again. To add a file: click Upload file, choose a PDF, Word file, JPG, PNG, or .txt, then click Upload file. The text is saved for this company. The original file is kept so staff can download it later.",
                    "Klik Pengetahuan di menu kiri. Untuk taip: klik Simpan teks, isi Tajuk, taip harga, perkhidmatan, atau soalan, kemudian klik Simpan teks lagi. Untuk fail: klik Muat naik fail, pilih PDF, Word, JPG, PNG, atau .txt, kemudian klik Muat naik fail. Teks disimpan untuk syarikat ini. Fail asal disimpan supaya kakitangan boleh memuat turunnya kemudian.",
                    "在左侧菜单点击知识库。要自己输入：点击保存文字，填写标题，输入价格、服务或问题，再点一次保存文字。要加文件：点击上传文件，选择 PDF、Word、JPG、PNG 或 .txt，再点上传文件。文字会存入这家公司。原始文件会保留，职员之后可以下载。",
                    "knowledge", "train", "upload", "faq", "price", "harga", "latih", "知识", "上传", "训练"),
            new Topic(
                    "Connect WhatsApp and Messenger for the workspace. The same bot answers both. Staff read and reply in Chatbot. A handover stays with staff until Resume bot.",
                    "Sambungkan WhatsApp dan Messenger untuk ruang kerja. Bot yang sama menjawab kedua-duanya. Staf membaca dan membalas dalam Chatbot.",
                    "为工作区连接 WhatsApp 和 Messenger。同一个机器人回复两边。员工在 Chatbot 里查看和回复。",
                    "whatsapp", "messenger", "channel", "inbox", "saluran"),
            new Topic(
                    "The bot reads the customer's mood and changes the tone only. A sad note stays warm. A keen booking gets one clear next step. The facts it uses do not change with the mood.",
                    "Bot membaca mood pelanggan dan hanya mengubah nada. Nota sedih kekal lembut. Tempahan yang berminat mendapat satu langkah seterusnya yang jelas.",
                    "机器人会读客户的情绪，并且只改变语气。难过的话会保持温和。很想预约的人会得到一个明确的下一步。情绪不会改变它使用的事实。",
                    "mood", "emotion", "tone", "angry", "sad", "心情", "情绪", "语气"),
            new Topic(
                    "Social Publisher has Posts, Video jobs, and Voice jobs. One line such as 15s video and post Monday to Wednesday saves one video job and schedules a Facebook post for each of those days at 10:00 Asia/Kuala Lumpur. The length stays in the prompt. The video file is not attached to the posts. You can also write a caption and pick a date yourself.",
                    "Penerbit sosial ada Siaran, Kerja video, dan Kerja suara. Satu ayat seperti 15s video and post Monday to Wednesday menyimpan satu kerja video dan menjadualkan siaran Facebook untuk setiap hari itu pada 10:00 Asia/Kuala Lumpur. Panjang kekal dalam arahan. Fail video tidak dilampirkan pada siaran. Anda juga boleh tulis kapsyen dan pilih tarikh sendiri.",
                    "社交发布有帖子、视频任务和语音任务。一行如 15s video and post Monday to Wednesday 会保存一个视频任务，并在吉隆坡时间每天 10:00 为这些日子各排一条 Facebook 帖。时长写在提示里。视频文件不会附在帖子上。也可以自己写文案并选日期。",
                    "social", "post", "caption", "facebook", "instagram", "video", "voice", "command", "schedule", "视频", "发帖", "社交", "声音"),
            new Topic(
                    "On Dashboard, Today in Asia/Kuala Lumpur counts confirmed bookings, open handovers, posts scheduled today, video jobs created today, stamps added today, and AI replies today. Revenue is real customer payments (deposit/full Stripe links paid minus refunds, mock excluded); manage links and Stripe setup on the Payments page.",
                    "Pada Papan pemuka, Hari ini dalam Asia/Kuala Lumpur mengira tempahan disahkan, serahan yang masih terbuka, siaran dijadualkan hari ini, kerja video dicipta hari ini, setem ditambah hari ini, dan balasan AI hari ini. Hasil kekal 0 kerana tiada hasil disimpan.",
                    "仪表板上，今天（吉隆坡时间）统计已确认预约、仍开放的转人工、今天排期的帖子、今天创建的视频任务、今天加的印章，以及今天的 AI 回复。收入保持 0，因为没有存储收入。",
                    "today", "dashboard", "ops", "papan", "仪表", "今天"),
            new Topic(
                    "AI Engine Hub is where you assign the chat, video, and voice engines. Video jobs and voice jobs are created on the tabs in Social Publisher.",
                    "Enjin AI ialah tempat tetapkan enjin sembang, video, dan suara. Kerja video dan kerja suara dicipta pada tab dalam Penerbit sosial.",
                    "AI 引擎中心用来指定聊天、视频和语音引擎。视频任务和语音任务在社交发布的标签里创建。",
                    "engine", "runway", "enjin", "引擎"),
            new Topic(
                    "Write to admin@antcore.ai. The privacy note is at /privacy and the terms are at /terms.",
                    "Tulis kepada admin@antcore.ai. Nota privasi ada di /privacy dan terma di /terms.",
                    "请写信到 admin@antcore.ai。隐私说明在 /privacy，条款在 /terms。",
                    "contact", "email", "privacy", "admin", "terms", "hubungi", "隐私", "联系")
    };
}
