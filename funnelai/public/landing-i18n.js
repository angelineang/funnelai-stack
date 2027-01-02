(function () {
  var copy = {
    en: {
      lang: { group: "Language" },
      nav: { product: "Product", funnel: "Full funnel", mood: "Mood", platform: "Platform", how: "How it works", engine: "AI engine", brain: "How the AI brain works", faq: "FAQ", plans: "Plans", legal: "Legal", terms: "Terms of service", more: "More", industries: "Industries", signin: "Sign in", career: "Career" },
      hero: {
        title: "The AI that <em>grows together</em> with your business",
        lede: "Antcore is the connected workspace for clinics, retailers and service teams in Kuala Lumpur, Selangor and across Malaysia. One private memory answers WhatsApp and Messenger, books the next visit, updates your CRM, and keeps social posts moving — in English, Bahasa Malaysia and 中文 — while your team can take over any chat. It reads the customer's mood and answers in that tone.",
        enter: "Enter the platform",
        request: "Request private access",
        t1: "Reads the mood",
        t2: "English · Bahasa Malaysia · 中文",
        t3: "WhatsApp · Messenger · Facebook · Instagram · TikTok · XHS",
        t4: "Kuala Lumpur · Selangor · Malaysia"
      },
      film: { k: "The Antcore film", h: "From the first message to the next booking", p: "One private memory answers WhatsApp and Messenger in English, Bahasa Malaysia and 中文 — mood-aware, team-confirmed bookings, CRM and social in one connected workspace.", play: "Watch the film · 52 seconds" },
      funnel: {
        h: "One system for the entire customer journey",
        p: "From the first message to the next booking. Antcore keeps attract, nurture and convert in one colony, so nothing is lost between a post, a chat and a confirmed visit.",
        a: { k: "Attract", h: "Be seen by the right people", p: "Draft captions and short videos in your brand voice, then schedule them. Weekly auto-post can publish from your own knowledge, and you still review before anything goes live." },
        n: { k: "Nurture", h: "Answer every enquiry, instantly", p: "WhatsApp and Messenger replies use your business knowledge, with the best passages ranked first. Customers can book a free slot, or your team can take the chat with the full history." },
        c: { k: "Convert", h: "Turn conversations into sales", p: "Name, phone and visit details land in the CRM with tags and a next step. Leads are scored and followed up, and staff see the same conversation when a person should step in." }
      },
      mood: {
        h: "It hears the mood, then answers in that tone",
        p: "The facts stay the same. A sad note stays warm. Someone keen to book gets one clear next step. An angry message gets a short, calm reply, with no sales pitch. English, Bahasa Malaysia, and 中文.",
        sad: { k: "Sad", h: "Warm first", p: "Feelings come before the next step. The reply stays kind. It does not joke or diagnose." },
        ex: { k: "Excited", h: "Match the energy", p: "An upbeat reply, then one easy next step: book, consult, or send the options." },
        ax: { k: "Anxious", h: "Calm and short", p: "Worry about pain or safety is softened. Nothing scary is added." },
        an: { k: "Angry", h: "No pitch", p: "One apology, then one question so the clinic can follow up. No treatment is pushed." }
      },
      feat: { h: "Everything a marketing team does, automated", p: "No-code setup. Choose your industry, connect the channels your customers already use, and let Antcore reply, book, post and hand over." },
      featMore: "Compare AI engines →",
      feats: [
        { t: "AI Engine Hub", p: "Your AI, your choice. Orchestrated LLM, or your own chat, video and voice engines — each job goes to the model that fits it." },
        { t: "Funnel Builder", p: "Map the journey: new enquiry, AI reply or human handover, then CRM. Industry templates for clinics, retail and services." },
        { t: "Social Publisher", p: "Plan captions and short videos, schedule the week, and auto-post from your knowledge. Comment replies can stay on-brand." },
        { t: "AI Chatbot & Inbox", p: "WhatsApp and Messenger in one place. English, Bahasa Malaysia and 中文, with a shared history when staff take over." },
        { t: "CRM & Bookings", p: "Capture name, phone and the visit, confirm a free slot, and keep tags, ownership and follow-up on the same record." },
        { t: "Human handover", p: "Route the chats that need a person — medical questions, complaints, or a live agent — with the conversation still in view." },
        { t: "Reads the mood", p: "Angry, anxious, sad, excited, or just browsing — the reply matches. A sad note stays warm. A keen booking gets one clear next step, in English, Bahasa Malaysia, or 中文." }
      ],
      how: {
        h: "Live in three steps",
        s1: { h: "Tell us your business", p: "Upload your menu, price list, services and the questions customers ask. Antcore turns that into a private memory only your workspace can search." },
        s2: { h: "Connect your channels", p: "Link WhatsApp, Messenger, Facebook, Instagram and TikTok. In the AI Engine Hub, bring your own model or use the Orchestrated LLM — including video and voice." },
        s3: { h: "Let the colony work", p: "Enquiries are answered, appointments can be confirmed, posts go out on schedule, and your team steps in when a person is needed. Results stay on one dashboard." }
      },
      mem: {
        h: "How your memory works",
        p: "The longer Antcore works for you, the more it knows. Here is what happens behind the scenes.",
        c1: { h: "Your knowledge becomes memory", p: "Everything you upload, from price lists to FAQs, is turned into a memory the AI can search in an instant.", s: "Multi-vector embedding · Multi-algorithm" },
        c2: { h: "Kept in your own vault", p: "Your memory lives in a private, isolated workspace. No other business can see it, and it is never shared.", s: "Isolated workspace · row-level security" },
        c3: { h: "Sharper with every conversation", p: "Before each reply, Antcore recalls the most relevant facts, re-ranks them, then the best model for that question writes the answer — warmer when the customer is unsure, precise when they ask for a price.", s: "Retrieval · rerank · routed models" }
      },
      flow: {
        h: "Watch the automation at work",
        p: "Follow one customer from the first post they see to a confirmed sale. Every step runs on its own.",
        loop: "Every conversation is saved to your private memory, so the next answer is better",
        still: "Six steps, fully automated, getting smarter with every customer.",
        end: "The conversation is saved to your private memory, so next time Antcore answers even better.",
        steps: [
          ["Attract", "AI writes and posts your content", "A post goes out on Instagram, Facebook and TikTok, written in your brand voice."],
          ["Enquiry", "A customer sends a message", "Someone sees the post and messages you on WhatsApp, Instagram or your website."],
          ["Protect", "Personal details are masked", "The privacy filter removes IC and phone numbers before anything reaches an AI model."],
          ["Answer", "Replied to in seconds", "Your private memory finds the right facts and the best AI model writes the reply, in their language."],
          ["Follow up", "Saved and followed up", "The lead is scored, saved to your CRM and followed up automatically until they are ready."],
          ["Convert", "Booking or sale confirmed", "The customer books or buys, and you see the result in your dashboard."]
        ]
      },
      eng: {
        h: "Choose your AI engine",
        p: "Use the AI you already pay for, or let Antcore run it for you. You can switch at any time from the AI Engine Hub.",
        brain: "How the AI brain works →",
        opt: "Option one",
        byo: {
          h: "Bring your own AI",
          for: "For businesses that already have an AI account and want full control.",
          l1: "Connect OpenAI, Claude, Gemini, Grok, DeepSeek, Kimi or Groq with your own key",
          l2: "Pay your AI provider directly for what you use",
          l3: "Choose which model handles each task",
          l4: "Your private memory included, with standard search"
        },
        rec: "Recommended",
        orch: {
          h: "Antcore Orchestrated LLM",
          for: "Our own engine, tuned for marketing and sales in Southeast Asia.",
          l1: "More accurate answers, drawn from your private memory",
          l2: "Fewer tokens used, so every conversation costs less",
          l3: "Each task is routed to the model best suited to it",
          l4: "No API keys to set up, one simple bill"
        },
        why: {
          h: "Why the Orchestrated LLM is more accurate, and costs less",
          p: "No single AI model is best at everything. When one model does every job, it is given more text than it needs and answers some tasks better than others. Antcore works like a well-run colony: each job goes to the worker best suited to it."
        },
        w1: { h: "Find exactly the right facts", p: "Multi-vector embedding and several search algorithms work together to pull only the facts that matter from your private memory." },
        w2: { h: "Prepare a focused brief", p: "Our handover logic turns the question and those facts into a short, precise brief, so nothing irrelevant is sent." },
        w3: { h: "Hand it to the best model", p: "Each task goes to the model that does it best, whether writing, reasoning or translating, then the answer comes back to you." }
      },
      cmp: {
        byo: "Bring your own AI",
        orch: "Antcore Orchestrated LLM",
        short: "Orchestrated LLM",
        r1: { h: "Who does the work", a: "One model handles every task", b: "Each task goes to the best-suited model" },
        r2: { h: "Finding your facts", a: "Standard memory search", b: "Multi-vector embedding with multiple search algorithms" },
        r3: { h: "What the AI receives", a: "Longer, less filtered context", b: "A focused brief prepared by handover logic" },
        r4: { h: "Accuracy", a: "Limited to one model’s strengths", b: "Higher, as each step uses the right tool" },
        r5: { h: "Token use", a: "Higher, as more text is sent each time", b: "Lower, as only what is needed is sent" },
        r6: { h: "Setup and billing", a: "Your own key, billed by your provider", b: "No keys needed, one Antcore bill" }
      },
      viz: { key: "Your own API key", byo: "One model at a time handles every task", orch: "Antcore sends each task to the model best suited to it" },
      plan: {
        h: "Choose your colony size",
        p: "Every plan includes the full funnel. Prices in RM. Yearly billing saves 15% — the per-month price is shown, billed once a year.",
        request: "Request access",
        talk: "Contact sales",
        chosen: "Most chosen",
        monthly: "Monthly",
        yearly: "Yearly — save 15%",
        perMonth: "/mo",
        billedMonthly: "Billed monthly",
        custom: "Custom",
        agencyNote: "Custom pricing — talk to us",
        f: { h: "Free", for: "Starter — try the platform", l1: "1 AI chatbot", l2: "1 connected channel", l3: "20 knowledge items", l4: "50,000 tokens / mo", l5: "Platform tokens only", billedYearly: "Free forever" },
        s: { h: "Sprout", for: "For solo founders and single outlets", l1: "1 AI chatbot", l2: "3 connected channels", l3: "200 knowledge items", l4: "500,000 tokens / mo", l5: "Lead inbox and basic CRM", billedYearly: "Billed yearly: RM2,028/yr" },
        g: { h: "Grove", for: "For growing brands with a small team", l1: "5 AI chatbots with distinct personalities", l2: "10 connected channels", l3: "2,000 knowledge items", l4: "5,000,000 tokens / mo", l5: "Funnel builder and follow-up automation", billedYearly: "Billed yearly: RM5,088/yr" },
        c: { h: "Agency", for: "For agencies and multi-outlet groups", l1: "999 chatbots", l2: "50 connected channels", l3: "50,000 knowledge items", l4: "50,000,000 tokens / mo", l5: "White-label client reporting", billedYearly: "Custom pricing — talk to us" }
      },
      faq: {
        h: "Questions about AI chat in Malaysia",
        p: "Built for the way KL, Selangor and Malaysia teams actually work: one conversation, then the next booking.",
        q1: "Which businesses can use Antcore?",
        a1: "Clinics, beauty brands, restaurants, retailers and agencies. For healthcare, use the assistant for enquiries and appointments, and route clinical questions to qualified staff.",
        q2: "Can it reply in English, Bahasa Malaysia and Chinese?",
        a2: "Yes. Set the agent’s language and your own wording. Test answers and handover rules before customers see them.",
        q3: "Can my team take over a conversation?",
        a3: "Yes. AI replies and human handover share the inbox, so staff see the full chat when a person should step in.",
        q4: "What do I need to get started?",
        a4: "Your services and prices, the channels you want, and when a chat should reach your team. Write to <a href=\"mailto:admin@antcore.ai\">admin@antcore.ai</a>."
      },
      legal: {
        h: "Your customers' data, protected by design",
        p: "Antcore is built to comply with Malaysia's Personal Data Protection Act 2010, as amended in 2024. Privacy is not a setting you switch on. It is written into how the system works.",
        demo: "Example of personal details being masked before reaching an AI model",
        incoming: "Customer message",
        outgoing: "What the AI model receives",
        sampleIn: "Hi, I'd like to book a consultation. My IC is <mark class=\"pii\" data-r=\"[IC number removed]\">990101-14-0000</mark> and my number is <mark class=\"pii\" data-r=\"[phone number removed]\">012-345 6789</mark>.",
        sampleOut: "Hi, I'd like to book a consultation. My IC is <mark class=\"safe\">[IC number removed]</mark> and my number is <mark class=\"safe\">[phone number removed]</mark>.",
        note: "Sample message for illustration.",
        shield: "Antcore privacy filter",
        c1: { h: "Personal identifiers stay with us", p: "IC (MyKad) numbers and phone numbers are detected and masked before any request reaches a public AI model." },
        c2: { h: "Hardcoded handover rules", p: "Sensitive steps follow fixed rules written into our system, not decisions made by AI, so they behave the same way every time." },
        c3: { h: "Isolated workspaces", p: "Each business's data lives in its own private workspace. No other business can see it." },
        c4: { h: "Built for the amended PDPA", p: "Designed around the 2024 amendments, which added data breach notification, data protection officers and data portability." }
      },
      access: {
        h: "Join the colony",
        note: "Antcore is opening to a limited number of businesses. Leave your email and we will reach out personally.",
        ph: "you@company.com",
        aria: "Email address",
        btn: "Request access",
        sending: "Sending your request…",
        fail: "We could not send that request. Write to admin@antcore.ai.",
        thanks: "Thank you. We will be in touch at {email}."
      },
      footer: {
        brand: "Antcore AI System · Kuala Lumpur, Malaysia",
        brain: "How the AI brain works",
        industries: "Industries",
        privacy: "Privacy policy",
        terms: "Terms of service",
        legal: "Legal and data protection",
        top: "Back to top"
      },
      shell: { hello: "Good day" },
      auth: {
        close: "Close",
        welcome: "Welcome back",
        sub: "Sign in to your Antcore workspace",
        google: "Continue with Google",
        or: "or use email and password",
        email: "Email or username",
        emailPh: "you@company.com or username",
        pass: "Password",
        new: "New password",
        newPh: "At least 8 characters",
        confirm: "Confirm password",
        confirmPh: "Repeat the new password",
        remember: "Remember me",
        forgot: "Forgot password?",
        signin: "Sign in",
        back: "Back to sign in",
        no: "No account?",
        newTitle: "New password",
        forgotTitle: "Forgot password",
        resetSub: "Choose a password of at least 8 characters.",
        forgotSub: "We email a link when this account has one. It lasts 30 minutes.",
        send: "Send reset link",
        save: "Save password",
        need: "Email or username and password are required.",
        reach: "Cannot reach antcore",
        unexpected: "Unexpected response",
        failed: "Request failed",
        enterAccount: "Enter the email or username for this account.",
        resetSent: "If that account has an email, a reset link is on its way.",
        short: "Password must be at least 8 characters.",
        mismatch: "The two passwords do not match.",
        updated: "Password updated. Sign in with the new one.",
        idle: "You were signed out after a period of no use.",
        gSigning: "Signing in with Google...",
        gNot: "Google sign-in is not set up on this server yet.",
        gUnknown: "No Antcore workspace uses this Google email. Ask an admin to invite it.",
        gDenied: "Google sign-in was cancelled.",
        gFailed: "Google sign-in did not finish. Try again."
      }
    },
    ms: {
      lang: { group: "Bahasa" },
      nav: { product: "Produk", funnel: "Corong penuh", mood: "Emosi", platform: "Platform", how: "Cara ia berfungsi", engine: "Enjin AI", brain: "Cara otak AI berfungsi", faq: "Soalan", plans: "Pelan", legal: "Undang-undang", terms: "Terma perkhidmatan", more: "Lagi", industries: "Industri", signin: "Log masuk", career: "Career" },
      hero: {
        title: "AI yang <em>tumbuh bersama</em> perniagaan anda",
        lede: "Antcore ialah ruang kerja berhubung untuk klinik, peruncit dan pasukan perkhidmatan di Kuala Lumpur, Selangor dan seluruh Malaysia. Satu memori peribadi menjawab WhatsApp dan Messenger, menempah lawatan seterusnya, mengemas kini CRM, dan meneruskan siaran sosial — dalam English, Bahasa Malaysia dan 中文 — sementara pasukan anda boleh mengambil alih mana-mana sembang. Ia membaca mood pelanggan dan menjawab dalam nada itu.",
        enter: "Masuk ke platform",
        request: "Minta akses peribadi",
        t1: "Membaca mood",
        t2: "English · Bahasa Malaysia · 中文",
        t3: "WhatsApp · Messenger · Facebook · Instagram · TikTok · XHS",
        t4: "Kuala Lumpur · Selangor · Malaysia"
      },
      film: { k: "Filem Antcore", h: "Dari mesej pertama ke tempahan seterusnya", p: "Satu memori peribadi menjawab WhatsApp dan Messenger dalam English, Bahasa Malaysia dan 中文 — peka pada emosi, tempahan disahkan pasukan anda, CRM dan sosial dalam satu ruang kerja.", play: "Tonton filem · 52 saat" },
      funnel: {
        h: "Satu sistem untuk seluruh perjalanan pelanggan",
        p: "Dari mesej pertama hingga tempahan seterusnya. Antcore menyimpan tarik, jaga dan tukar dalam satu koloni, supaya tiada apa yang hilang antara siaran, sembang dan lawatan yang disahkan.",
        a: { k: "Tarik", h: "Dilihat oleh orang yang tepat", p: "Draf kapsyen dan video pendek dalam suara jenama anda, kemudian jadualkannya. Siaran automatik mingguan boleh terbit daripada pengetahuan anda sendiri, dan anda masih semak sebelum apa-apa disiarkan." },
        n: { k: "Jaga", h: "Jawab setiap pertanyaan, serta-merta", p: "Balasan WhatsApp dan Messenger menggunakan pengetahuan perniagaan anda, dengan petikan terbaik di kedudukan hadapan. Pelanggan boleh tempah slot kosong, atau pasukan anda boleh ambil alih sembang dengan sejarah penuh." },
        c: { k: "Tukar", h: "Tukar perbualan menjadi jualan", p: "Nama, telefon dan butiran lawatan masuk ke CRM bersama tag dan langkah seterusnya. Prospek dinilai dan disusuli, dan kakitangan melihat perbualan yang sama apabila seseorang patut masuk." }
      },
      mood: {
        h: "Ia dengar mood, kemudian jawab dalam nada itu",
        p: "Fakta kekal sama. Nota sedih kekal lembut. Seseorang yang ingin menempah mendapat satu langkah seterusnya yang jelas. Mesej marah mendapat balasan pendek dan tenang, tanpa tawaran jualan. English, Bahasa Malaysia, dan 中文.",
        sad: { k: "Sedih", h: "Lembut dahulu", p: "Perasaan datang sebelum langkah seterusnya. Balasan kekal baik. Ia tidak bergurau atau membuat diagnosis." },
        ex: { k: "Teruja", h: "Ikut tenaga itu", p: "Balasan yang ceria, kemudian satu langkah mudah: tempah, berunding, atau hantar pilihan." },
        ax: { k: "Risau", h: "Tenang dan pendek", p: "Kebimbangan tentang sakit atau keselamatan dilembutkan. Tiada apa yang menakutkan ditambah." },
        an: { k: "Marah", h: "Tiada jualan", p: "Satu permintaan maaf, kemudian satu soalan supaya klinik boleh membuat susulan. Tiada rawatan dipaksa." }
      },
      feat: { h: "Apa yang pasukan pemasaran buat, diautomasikan", p: "Persediaan tanpa kod. Pilih industri anda, sambungkan saluran yang pelanggan sudah guna, dan biar Antcore membalas, menempah, menyiarkan dan menyerahkan." },
      featMore: "Bandingkan enjin AI →",
      feats: [
        { t: "AI Engine Hub", p: "AI anda, pilihan anda. Orchestrated LLM, atau enjin sembang, video dan suara anda sendiri — setiap kerja pergi ke model yang sesuai." },
        { t: "Pembina corong", p: "Petakan perjalanan: pertanyaan baharu, balasan AI atau serahan manusia, kemudian CRM. Templat industri untuk klinik, runcit dan perkhidmatan." },
        { t: "Penerbit sosial", p: "Rancang kapsyen dan video pendek, jadualkan minggu, dan siar automatik daripada pengetahuan anda. Balasan komen boleh kekal mengikut jenama." },
        { t: "Chatbot AI & peti masuk", p: "WhatsApp dan Messenger di satu tempat. English, Bahasa Malaysia dan 中文, dengan sejarah yang dikongsi apabila kakitangan mengambil alih." },
        { t: "CRM & tempahan", p: "Tangkap nama, telefon dan lawatan, sahkan slot kosong, dan simpan tag, pemilikan serta susulan pada rekod yang sama." },
        { t: "Serahan manusia", p: "Halakan sembang yang memerlukan seseorang — soalan perubatan, aduan, atau ejen langsung — dengan perbualan masih kelihatan." },
        { t: "Membaca mood", p: "Marah, risau, sedih, teruja, atau sekadar melihat — balasan sepadan. Nota sedih kekal lembut. Tempahan yang berminat mendapat satu langkah seterusnya yang jelas, dalam English, Bahasa Malaysia, atau 中文." }
      ],
      how: {
        h: "Hidup dalam tiga langkah",
        s1: { h: "Beritahu perniagaan anda", p: "Muat naik menu, senarai harga, perkhidmatan dan soalan yang pelanggan tanya. Antcore menukarnya menjadi memori peribadi yang hanya ruang kerja anda boleh cari." },
        s2: { h: "Sambungkan saluran anda", p: "Pautkan WhatsApp, Messenger, Facebook, Instagram dan TikTok. Di AI Engine Hub, bawa model anda sendiri atau guna Orchestrated LLM — termasuk video dan suara." },
        s3: { h: "Biar koloni bekerja", p: "Pertanyaan dijawab, temujanji boleh disahkan, siaran keluar mengikut jadual, dan pasukan anda masuk apabila seseorang diperlukan. Keputusan kekal pada satu papan pemuka." }
      },
      mem: {
        h: "Cara memori anda berfungsi",
        p: "Lebih lama Antcore bekerja untuk anda, lebih banyak yang ia tahu. Inilah yang berlaku di belakang tabir.",
        c1: { h: "Pengetahuan anda menjadi memori", p: "Semua yang anda muat naik, dari senarai harga hingga soalan lazim, ditukar menjadi memori yang AI boleh cari serta-merta.", s: "Pembenaman multi-vektor · Pelbagai algoritma" },
        c2: { h: "Disimpan dalam peti anda sendiri", p: "Memori anda tinggal dalam ruang kerja peribadi yang terasing. Tiada perniagaan lain boleh melihatnya, dan ia tidak pernah dikongsi.", s: "Ruang kerja terasing · keselamatan peringkat baris" },
        c3: { h: "Lebih tajam dengan setiap perbualan", p: "Sebelum setiap balasan, Antcore mengingati fakta yang paling relevan, menyusun semula, kemudian model terbaik untuk soalan itu menulis jawapan — lebih lembut apabila pelanggan tidak pasti, tepat apabila mereka minta harga.", s: "Carian · susun semula · model yang dihalakan" }
      },
      flow: {
        h: "Lihat automasi sedang bekerja",
        p: "Ikuti seorang pelanggan dari siaran pertama yang mereka lihat hingga jualan yang disahkan. Setiap langkah berjalan sendiri.",
        loop: "Setiap perbualan disimpan ke memori peribadi anda, supaya jawapan seterusnya lebih baik",
        still: "Enam langkah, automatik sepenuhnya, semakin bijak dengan setiap pelanggan.",
        end: "Perbualan disimpan ke memori peribadi anda, supaya lain kali Antcore menjawab dengan lebih baik.",
        steps: [
          ["Tarik", "AI menulis dan menyiarkan kandungan anda", "Satu siaran keluar di Instagram, Facebook dan TikTok, ditulis dalam suara jenama anda."],
          ["Pertanyaan", "Pelanggan menghantar mesej", "Seseorang melihat siaran dan mesej anda di WhatsApp, Instagram atau laman web anda."],
          ["Lindungi", "Butiran peribadi disembunyikan", "Penapis privasi membuang nombor IC dan telefon sebelum apa-apa sampai ke model AI."],
          ["Jawab", "Dibalas dalam beberapa saat", "Memori peribadi anda mencari fakta yang betul dan model AI terbaik menulis balasan, dalam bahasa mereka."],
          ["Susulan", "Disimpan dan disusuli", "Prospek dinilai, disimpan ke CRM anda dan disusuli secara automatik sehingga mereka bersedia."],
          ["Tukar", "Tempahan atau jualan disahkan", "Pelanggan menempah atau membeli, dan anda melihat hasilnya di papan pemuka."]
        ]
      },
      eng: {
        h: "Pilih enjin AI anda",
        p: "Guna AI yang anda sudah bayar, atau biar Antcore menjalankannya untuk anda. Anda boleh tukar pada bila-bila masa dari AI Engine Hub.",
        brain: "Cara otak AI berfungsi →",
        opt: "Pilihan satu",
        byo: {
          h: "Bawa AI anda sendiri",
          for: "Untuk perniagaan yang sudah ada akaun AI dan mahu kawalan penuh.",
          l1: "Sambungkan OpenAI, Claude, Gemini, Grok, DeepSeek, Kimi atau Groq dengan kunci anda sendiri",
          l2: "Bayar pembekal AI anda secara terus untuk apa yang anda guna",
          l3: "Pilih model mana yang mengendalikan setiap tugas",
          l4: "Memori peribadi anda disertakan, dengan carian standard"
        },
        rec: "Disyorkan",
        orch: {
          h: "Antcore Orchestrated LLM",
          for: "Enjin kami sendiri, ditala untuk pemasaran dan jualan di Asia Tenggara.",
          l1: "Jawapan lebih tepat, diambil daripada memori peribadi anda",
          l2: "Lebih sedikit token digunakan, jadi setiap perbualan lebih jimat",
          l3: "Setiap tugas dihalakan ke model yang paling sesuai",
          l4: "Tiada kunci API untuk disediakan, satu bil yang mudah"
        },
        why: {
          h: "Mengapa Orchestrated LLM lebih tepat, dan lebih jimat",
          p: "Tiada satu model AI yang terbaik dalam segala-galanya. Apabila satu model buat semua kerja, ia diberi lebih banyak teks daripada yang perlu dan menjawab sesetengah tugas lebih baik daripada yang lain. Antcore bekerja seperti koloni yang teratur: setiap kerja pergi kepada pekerja yang paling sesuai."
        },
        w1: { h: "Cari fakta yang tepat", p: "Pembenaman multi-vektor dan beberapa algoritma carian bekerja bersama untuk mengeluarkan hanya fakta yang penting daripada memori peribadi anda." },
        w2: { h: "Sediakan taklimat yang fokus", p: "Logik serahan kami menukar soalan dan fakta itu menjadi taklimat yang pendek dan tepat, supaya tiada yang tidak relevan dihantar." },
        w3: { h: "Serahkan kepada model terbaik", p: "Setiap tugas pergi ke model yang paling baik melakukannya, sama ada menulis, menaakul atau menterjemah, kemudian jawapan kembali kepada anda." }
      },
      cmp: {
        byo: "Bawa AI anda sendiri",
        orch: "Antcore Orchestrated LLM",
        short: "Orchestrated LLM",
        r1: { h: "Siapa buat kerja", a: "Satu model mengendalikan setiap tugas", b: "Setiap tugas pergi ke model yang paling sesuai" },
        r2: { h: "Mencari fakta anda", a: "Carian memori standard", b: "Pembenaman multi-vektor dengan pelbagai algoritma carian" },
        r3: { h: "Apa yang AI terima", a: "Konteks lebih panjang, kurang ditapis", b: "Taklimat fokus yang disediakan oleh logik serahan" },
        r4: { h: "Ketepatan", a: "Terhad kepada kekuatan satu model", b: "Lebih tinggi, kerana setiap langkah guna alat yang betul" },
        r5: { h: "Penggunaan token", a: "Lebih tinggi, kerana lebih banyak teks dihantar setiap kali", b: "Lebih rendah, kerana hanya yang diperlukan dihantar" },
        r6: { h: "Persediaan dan bil", a: "Kunci anda sendiri, dibilkan oleh pembekal anda", b: "Tiada kunci diperlukan, satu bil Antcore" }
      },
      viz: { key: "Kunci API anda sendiri", byo: "Satu model pada satu masa mengendalikan setiap tugas", orch: "Antcore menghantar setiap tugas ke model yang paling sesuai" },
      plan: {
        h: "Pilih saiz koloni anda",
        p: "Setiap pelan termasuk corong penuh. Harga dalam RM. Bil tahunan jimat 15% — harga sebulan dipaparkan, dibil sekali setahun.",
        request: "Minta akses",
        talk: "Hubungi jualan",
        chosen: "Paling dipilih",
        monthly: "Bulanan",
        yearly: "Tahunan — jimat 15%",
        perMonth: "/bln",
        billedMonthly: "Dibil bulanan",
        custom: "Custom",
        agencyNote: "Harga custom — hubungi kami",
        f: { h: "Percuma", for: "Permulaan — cuba platform", l1: "1 chatbot AI", l2: "1 saluran bersambung", l3: "20 item pengetahuan", l4: "50,000 token / bln", l5: "Token platform sahaja", billedYearly: "Percuma selamanya" },
        s: { h: "Sprout", for: "Untuk pengasas solo dan satu cawangan", l1: "1 chatbot AI", l2: "3 saluran bersambung", l3: "200 item pengetahuan", l4: "500,000 token / bln", l5: "Peti masuk prospek dan CRM asas", billedYearly: "Dibil tahunan: RM2,028/thn" },
        g: { h: "Grove", for: "Untuk jenama yang sedang berkembang dengan pasukan kecil", l1: "5 chatbot AI dengan personaliti berbeza", l2: "10 saluran bersambung", l3: "2,000 item pengetahuan", l4: "5,000,000 token / bln", l5: "Pembina corong dan automasi susulan", billedYearly: "Dibil tahunan: RM5,088/thn" },
        c: { h: "Agency", for: "Untuk agensi dan kumpulan berbilang cawangan", l1: "999 chatbot", l2: "50 saluran bersambung", l3: "50,000 item pengetahuan", l4: "50,000,000 token / bln", l5: "Laporan pelanggan label putih", billedYearly: "Harga custom — hubungi kami" }
      },
      faq: {
        h: "Soalan tentang sembang AI di Malaysia",
        p: "Dibina untuk cara pasukan KL, Selangor dan Malaysia benar-benar bekerja: satu perbualan, kemudian tempahan seterusnya.",
        q1: "Perniagaan mana boleh guna Antcore?",
        a1: "Klinik, jenama kecantikan, restoran, peruncit dan agensi. Untuk penjagaan kesihatan, guna pembantu untuk pertanyaan dan temujanji, dan halakan soalan klinikal kepada kakitangan yang layak.",
        q2: "Bolehkah ia membalas dalam English, Bahasa Malaysia dan Cina?",
        a2: "Ya. Tetapkan bahasa ejen dan ayat anda sendiri. Uji jawapan dan peraturan serahan sebelum pelanggan melihatnya.",
        q3: "Bolehkah pasukan saya mengambil alih perbualan?",
        a3: "Ya. Balasan AI dan serahan manusia berkongsi peti masuk, jadi kakitangan melihat sembang penuh apabila seseorang patut masuk.",
        q4: "Apa yang saya perlukan untuk bermula?",
        a4: "Perkhidmatan dan harga anda, saluran yang anda mahu, dan bila sembang patut sampai kepada pasukan anda. Tulis kepada <a href=\"mailto:admin@antcore.ai\">admin@antcore.ai</a>."
      },
      legal: {
        h: "Data pelanggan anda, dilindungi dari reka bentuk",
        p: "Antcore dibina untuk mematuhi Akta Perlindungan Data Peribadi Malaysia 2010, seperti yang dipinda pada 2024. Privasi bukan tetapan yang anda hidupkan. Ia ditulis dalam cara sistem berfungsi.",
        demo: "Contoh butiran peribadi yang disembunyikan sebelum sampai ke model AI",
        incoming: "Mesej pelanggan",
        outgoing: "Apa yang model AI terima",
        sampleIn: "Hai, saya ingin menempah konsultasi. No. IC saya ialah <mark class=\"pii\" data-r=\"[Nombor IC dibuang]\">990101-14-0000</mark> dan nombor saya ialah <mark class=\"pii\" data-r=\"[Nombor telefon dibuang]\">012-345 6789</mark>.",
        sampleOut: "Hai, saya ingin menempah konsultasi. No. IC saya ialah <mark class=\"safe\">[Nombor IC dibuang]</mark> dan nombor saya ialah <mark class=\"safe\">[Nombor telefon dibuang]</mark>.",
        note: "Mesej sampel untuk ilustrasi.",
        shield: "Penapis privasi Antcore",
        c1: { h: "Pengenal peribadi kekal dengan kami", p: "Nombor IC (MyKad) dan nombor telefon dikesan dan disembunyikan sebelum sebarang permintaan sampai ke model AI awam." },
        c2: { h: "Peraturan serahan yang tetap", p: "Langkah sensitif mengikut peraturan tetap yang ditulis dalam sistem kami, bukan keputusan AI, jadi ia berkelakuan sama setiap kali." },
        c3: { h: "Ruang kerja terasing", p: "Data setiap perniagaan tinggal dalam ruang kerja peribadinya sendiri. Tiada perniagaan lain boleh melihatnya." },
        c4: { h: "Dibina untuk PDPA yang dipinda", p: "Direka sekitar pindaan 2024, yang menambah pemberitahuan pelanggaran data, pegawai perlindungan data dan mudah alih data." }
      },
      access: {
        h: "Sertai koloni",
        note: "Antcore dibuka kepada bilangan perniagaan yang terhad. Tinggalkan e-mel anda dan kami akan menghubungi secara peribadi.",
        ph: "anda@syarikat.com",
        aria: "Alamat e-mel",
        btn: "Minta akses",
        sending: "Menghantar permintaan anda…",
        fail: "Permintaan itu tidak dapat dihantar. Tulis kepada admin@antcore.ai.",
        thanks: "Terima kasih. Kami akan menghubungi di {email}."
      },
      footer: {
        brand: "Antcore AI System · Kuala Lumpur, Malaysia",
        brain: "Cara otak AI berfungsi",
        industries: "Industri",
        privacy: "Dasar privasi",
        terms: "Terma perkhidmatan",
        legal: "Undang-undang dan perlindungan data",
        top: "Kembali ke atas"
      },
      shell: { hello: "Selamat sejahtera" },
      auth: {
        close: "Tutup",
        welcome: "Selamat kembali",
        sub: "Log masuk ke ruang kerja Antcore anda",
        google: "Teruskan dengan Google",
        or: "atau guna e-mel dan kata laluan",
        email: "E-mel atau nama pengguna",
        emailPh: "anda@syarikat.com atau nama pengguna",
        pass: "Kata laluan",
        new: "Kata laluan baharu",
        newPh: "Sekurang-kurangnya 8 aksara",
        confirm: "Sahkan kata laluan",
        confirmPh: "Ulang kata laluan baharu",
        remember: "Ingat saya",
        forgot: "Lupa kata laluan?",
        signin: "Log masuk",
        back: "Kembali ke log masuk",
        no: "Tiada akaun?",
        newTitle: "Kata laluan baharu",
        forgotTitle: "Lupa kata laluan",
        resetSub: "Pilih kata laluan sekurang-kurangnya 8 aksara.",
        forgotSub: "Kami e-mel pautan apabila akaun ini mempunyainya. Ia sah 30 minit.",
        send: "Hantar pautan set semula",
        save: "Simpan kata laluan",
        need: "E-mel atau nama pengguna dan kata laluan diperlukan.",
        reach: "Tidak dapat menghubungi antcore",
        unexpected: "Jawapan tidak dijangka",
        failed: "Permintaan gagal",
        enterAccount: "Masukkan e-mel atau nama pengguna untuk akaun ini.",
        resetSent: "Jika akaun itu ada e-mel, pautan set semula sedang dihantar.",
        short: "Kata laluan mestilah sekurang-kurangnya 8 aksara.",
        mismatch: "Dua kata laluan tidak sepadan.",
        updated: "Kata laluan dikemas kini. Log masuk dengan yang baharu.",
        idle: "Anda telah log keluar kerana tiada aktiviti.",
        gSigning: "Sedang log masuk dengan Google...",
        gNot: "Log masuk Google belum disediakan pada pelayan ini.",
        gUnknown: "Tiada ruang kerja Antcore menggunakan e-mel Google ini. Minta pentadbir untuk menjemputnya.",
        gDenied: "Log masuk Google dibatalkan.",
        gFailed: "Log masuk Google tidak selesai. Cuba lagi."
      }
    },
    zh: {
      lang: { group: "语言" },
      nav: { product: "产品", funnel: "全流程", mood: "心情", platform: "平台", how: "运作方式", engine: "AI 引擎", brain: "AI 大脑如何工作", faq: "常见问题", plans: "方案", legal: "法律", terms: "服务条款", more: "更多", industries: "行业", signin: "登录", career: "Career" },
      hero: {
        title: "与生意<em>一同成长</em>的 AI",
        lede: "Antcore 是面向吉隆坡、雪兰莪及全马来西亚诊所、零售与服务团队的相连工作台。同一份私有记忆回答 WhatsApp 和 Messenger、预约下一次到访、更新 CRM，并持续推进社交帖文——支持 English、Bahasa Malaysia 与中文——团队可以随时接手任何对话。它会读懂顾客的心情，并用同样的语气回复。",
        enter: "进入平台",
        request: "申请内测",
        t1: "读懂心情",
        t2: "English · Bahasa Malaysia · 中文",
        t3: "WhatsApp · Messenger · Facebook · Instagram · TikTok · XHS",
        t4: "吉隆坡 · 雪兰莪 · 马来西亚"
      },
      film: { k: "Antcore 品牌影片", h: "从第一条消息到下一次预约", p: "一份专属记忆以 English、Bahasa Malaysia 和中文回复 WhatsApp 与 Messenger——感知情绪、团队确认预约，CRM 与社交运营尽在一个工作台。", play: "观看影片 · 52 秒" },
      funnel: {
        h: "一套系统走完顾客旅程",
        p: "从第一条消息到下一次预约。Antcore 把吸引、培育和转化放在同一个群落里，帖子、对话和已确认的到访之间不会丢东西。",
        a: { k: "吸引", h: "让对的人看见你", p: "用您的品牌语气起草配文和短视频，然后排期。每周自动发布可以从您自己的知识发出，上线前您仍然可以审阅。" },
        n: { k: "培育", h: "每条咨询都立刻回答", p: "WhatsApp 和 Messenger 的回复使用您的业务知识，最相关的段落排在前面。顾客可以预约空档，团队也可以带着完整记录接手对话。" },
        c: { k: "转化", h: "把对话变成销售", p: "姓名、电话和到访信息连同标签和下一步进入 CRM。线索会被评分并跟进，需要人工时，员工看到的是同一段对话。" }
      },
      mood: {
        h: "它先听心情，再用同样的语气回答",
        p: "事实保持不变。难过的消息保持温和。想预约的人只得到一个清楚的下一步。生气的消息得到短而平静的回复，不推销。English、Bahasa Malaysia 和中文。",
        sad: { k: "难过", h: "先温柔", p: "感受在下一步之前。回复保持善意。它不开玩笑，也不做诊断。" },
        ex: { k: "兴奋", h: "跟上这股劲", p: "先回应这份高兴，再给一个容易的下一步：预约、咨询，或把选项发过去。" },
        ax: { k: "不安", h: "平静、简短", p: "对疼痛或安全的担心会被放轻。不会再加吓人的内容。" },
        an: { k: "生气", h: "不推销", p: "先致歉，再问一个问题，方便诊所跟进。不推疗程。" }
      },
      feat: { h: "营销团队要做的事，自动完成", p: "无需写代码。选择您的行业，接上顾客已经在用的渠道，让 Antcore 回复、预约、发帖并转交。" },
      featMore: "比较 AI 引擎 →",
      feats: [
        { t: "AI 引擎中心", p: "您的 AI，您来选。Orchestrated LLM，或您自己的对话、视频和语音引擎——每项工作交给合适的模型。" },
        { t: "漏斗搭建", p: "画出旅程：新咨询、AI 回复或人工转交，然后进入 CRM。为诊所、零售和服务准备了行业模板。" },
        { t: "社交发布", p: "安排配文和短视频，排好一周，并按您的知识自动发帖。评论回复可以保持品牌语气。" },
        { t: "AI 聊天与收件箱", p: "WhatsApp 和 Messenger 放在一处。支持 English、Bahasa Malaysia 和中文，员工接手时历史是共用的。" },
        { t: "CRM 与预约", p: "记下姓名、电话和到访，确认一个空档，并把标签、负责人与跟进留在同一条记录上。" },
        { t: "人工转交", p: "把需要人的对话交出去——医疗问题、投诉，或要求真人——对话仍然看得到。" },
        { t: "读懂心情", p: "生气、不安、难过、兴奋，或只是看看——回复会跟上。难过的消息保持温和。想预约的人得到一个清楚的下一步，用 English、Bahasa Malaysia 或中文。" }
      ],
      how: {
        h: "三步上线",
        s1: { h: "告诉我们您的业务", p: "上传菜单、价目、服务和顾客会问的问题。Antcore 把它变成只有您的工作台能搜索的私有记忆。" },
        s2: { h: "连接您的渠道", p: "接上 WhatsApp、Messenger、Facebook、Instagram 和 TikTok。在 AI 引擎中心，使用您自己的模型，或使用 Orchestrated LLM——包括视频和语音。" },
        s3: { h: "让群落开始工作", p: "咨询得到回答，预约可以确认，帖子按计划发出，需要人的时候团队接手。结果留在同一块仪表板上。" }
      },
      mem: {
        h: "您的记忆如何工作",
        p: "Antcore 为您工作得越久，它知道得越多。幕后发生的是这些。",
        c1: { h: "您的知识变成记忆", p: "您上传的一切，从价目到常见问题，都会变成 AI 可以立刻搜索的记忆。", s: "多向量嵌入 · 多种算法" },
        c2: { h: "放在您自己的保险库", p: "您的记忆住在独立的私有工作台里。其他公司看不见，也绝不会被分享。", s: "隔离工作台 · 行级安全" },
        c3: { h: "每次对话都更准", p: "每次回复前，Antcore 召回最相关的事实，重新排序，再由最适合这个问题的模型来写——顾客不确定时更温和，问价格时更精确。", s: "检索 · 重排 · 分流模型" }
      },
      flow: {
        h: "看自动化如何工作",
        p: "跟着一位顾客，从他们看见的第一条帖子到已确认的成交。每一步自己运行。",
        loop: "每段对话都会存进您的私有记忆，所以下一次回答更好",
        still: "六步，全部自动，并随着每位顾客变得更懂。",
        end: "这段对话会存进您的私有记忆，所以下次 Antcore 回答得更好。",
        steps: [
          ["吸引", "AI 撰写并发布您的内容", "一条帖子发到 Instagram、Facebook 和 TikTok，用的是您的品牌语气。"],
          ["咨询", "顾客发来一条消息", "有人看见帖子，并在 WhatsApp、Instagram 或您的网站上发消息。"],
          ["保护", "个人信息被遮住", "隐私过滤会在任何内容到达 AI 模型之前去掉身份证号和电话号码。"],
          ["回答", "几秒内回复", "您的私有记忆找到对的事实，最合适的 AI 模型用对方的语言写下回复。"],
          ["跟进", "保存并跟进", "线索被评分、存进 CRM，并自动跟进，直到他们准备好。"],
          ["转化", "预约或成交已确认", "顾客预约或购买，您在仪表板上看到结果。"]
        ]
      },
      eng: {
        h: "选择您的 AI 引擎",
        p: "用您已经在付费的 AI，或让 Antcore 为您运行。您可以随时在 AI 引擎中心切换。",
        brain: "AI 大脑如何工作 →",
        opt: "方案一",
        byo: {
          h: "使用您自己的 AI",
          for: "适合已经有 AI 账号、并希望完全自己掌控的企业。",
          l1: "用您自己的密钥连接 OpenAI、Claude、Gemini、Grok、DeepSeek、Kimi 或 Groq",
          l2: "按实际用量直接向您的 AI 提供商付费",
          l3: "选择哪个模型负责哪项工作",
          l4: "包含您的私有记忆，使用标准搜索"
        },
        rec: "推荐",
        orch: {
          h: "Antcore Orchestrated LLM",
          for: "我们自己的引擎，为东南亚的营销和销售调过。",
          l1: "答案更准，取自您的私有记忆",
          l2: "用掉的 token 更少，所以每段对话更省",
          l3: "每项工作分流到最适合它的模型",
          l4: "不用配置 API 密钥，一张账单"
        },
        why: {
          h: "为什么 Orchestrated LLM 更准，也更省",
          p: "没有一个 AI 模型样样都最强。当一个模型做所有工作，它会被塞进过多文字，有些任务也会答得一般。Antcore 像一个安排妥当的群落：每项工作交给最适合的成员。"
        },
        w1: { h: "只找出对的事实", p: "多向量嵌入和多种搜索算法一起工作，只从您的私有记忆里取出有用的事实。" },
        w2: { h: "准备一份聚焦的简报", p: "我们的交接逻辑把问题和这些事实收成一份短而准确的简报，不相关的内容不会送出去。" },
        w3: { h: "交给最合适的模型", p: "每项工作交给最擅长它的模型，无论是写作、推理还是翻译，答案再回到您这里。" }
      },
      cmp: {
        byo: "使用您自己的 AI",
        orch: "Antcore Orchestrated LLM",
        short: "Orchestrated LLM",
        r1: { h: "谁来做", a: "一个模型处理所有任务", b: "每项任务交给最合适的模型" },
        r2: { h: "查找您的事实", a: "标准记忆搜索", b: "多向量嵌入，配合多种搜索算法" },
        r3: { h: "AI 收到什么", a: "更长、过滤更少的上下文", b: "由交接逻辑准备的聚焦简报" },
        r4: { h: "准确度", a: "受限于一个模型的长处", b: "更高，因为每一步用对的工具" },
        r5: { h: "Token 用量", a: "更高，因为每次送出更多文字", b: "更低，因为只送需要的内容" },
        r6: { h: "设置与账单", a: "您自己的密钥，由提供商计费", b: "不需要密钥，一张 Antcore 账单" }
      },
      viz: { key: "您自己的 API 密钥", byo: "一次由一个模型处理所有任务", orch: "Antcore 把每项任务发给最合适的模型" },
      plan: {
        h: "选择群落规模",
        p: "每个方案都包含完整漏斗。价格以 RM 计算。按年计费省 15% — 显示每月价格，每年计费一次。",
        request: "申请开通",
        talk: "联系销售",
        chosen: "最多人选",
        monthly: "按月",
        yearly: "按年 — 省 15%",
        perMonth: "/月",
        billedMonthly: "按月计费",
        custom: "定制",
        agencyNote: "定制价格 — 联系我们",
        f: { h: "Free", for: "入门 — 试用平台", l1: "1 个 AI 聊天机器人", l2: "1 个已连接渠道", l3: "20 条知识", l4: "每月 50,000 token", l5: "仅平台 token", billedYearly: "永久免费" },
        s: { h: "Sprout", for: "适合个人创始人和单店", l1: "1 个 AI 聊天机器人", l2: "3 个已连接渠道", l3: "200 条知识", l4: "每月 500,000 token", l5: "线索收件箱和基础 CRM", billedYearly: "按年计费：RM2,028/年" },
        g: { h: "Grove", for: "适合有小团队的成长品牌", l1: "5 个个性不同的 AI 聊天机器人", l2: "10 个已连接渠道", l3: "2,000 条知识", l4: "每月 5,000,000 token", l5: "漏斗搭建和跟进自动化", billedYearly: "按年计费：RM5,088/年" },
        c: { h: "Agency", for: "适合代理商和多门店集团", l1: "999 个聊天机器人", l2: "50 个已连接渠道", l3: "50,000 条知识", l4: "每月 50,000,000 token", l5: "白标客户报告", billedYearly: "定制价格 — 联系我们" }
      },
      faq: {
        h: "关于马来西亚 AI 对话的问题",
        p: "按吉隆坡、雪兰莪和马来西亚团队真正的工作方式来做：一段对话，然后是下一次预约。",
        q1: "哪些生意可以用 Antcore？",
        a1: "诊所、美容品牌、餐厅、零售和代理商。医疗场景请把助手用于咨询和预约，诊疗问题交给合格的员工。",
        q2: "它能用英文、马来文和中文回复吗？",
        a2: "可以。设置坐席的语言和您自己的说法。在顾客看到之前，先测试回答和转交规则。",
        q3: "我的团队可以接手一段对话吗？",
        a3: "可以。AI 回复和人工转交共用收件箱，需要人接手时，员工看得到完整对话。",
        q4: "开始需要准备什么？",
        a4: "您的服务和价格、想连接的渠道，以及什么时候对话应该到团队手里。写信给 <a href=\"mailto:admin@antcore.ai\">admin@antcore.ai</a>。"
      },
      legal: {
        h: "顾客的数据，从设计上就被保护",
        p: "Antcore 按马来西亚 2010 年个人数据保护法及其 2024 年修订来构建。隐私不是一个您打开的开关。它写在系统的工作方式里。",
        demo: "个人信息在到达 AI 模型之前被遮住的示例",
        incoming: "顾客消息",
        outgoing: "AI 模型收到的内容",
        sampleIn: "您好，我想预约咨询。我的身份证号是 <mark class=\"pii\" data-r=\"[身份证号已移除]\">990101-14-0000</mark>，我的电话是 <mark class=\"pii\" data-r=\"[电话号码已移除]\">012-345 6789</mark>。",
        sampleOut: "您好，我想预约咨询。我的身份证号是 <mark class=\"safe\">[身份证号已移除]</mark>，我的电话是 <mark class=\"safe\">[电话号码已移除]</mark>。",
        note: "示例消息，仅供说明。",
        shield: "Antcore 隐私过滤",
        c1: { h: "个人标识留在我们这里", p: "身份证（MyKad）号码和电话号码会在任何请求到达公开 AI 模型之前被识别并遮住。" },
        c2: { h: "写死的转交规则", p: "敏感步骤遵循写进系统的固定规则，而不是由 AI 临时决定，所以每次行为一致。" },
        c3: { h: "隔离的工作台", p: "每家公司的数据住在自己的私有工作台里。其他公司看不见。" },
        c4: { h: "按修订后的 PDPA 来做", p: "围绕 2024 年修订设计，其中增加了数据泄露通知、数据保护官和数据可携带。" }
      },
      access: {
        h: "加入群落",
        note: "Antcore 正在向少数企业开放。留下邮箱，我们会亲自联系您。",
        ph: "you@company.com",
        aria: "电子邮箱",
        btn: "申请开通",
        sending: "正在发送您的申请…",
        fail: "这份申请没有发出去。请写信给 admin@antcore.ai。",
        thanks: "谢谢。我们会通过 {email} 与您联系。"
      },
      footer: {
        brand: "Antcore AI System · 马来西亚吉隆坡",
        brain: "AI 大脑如何工作",
        industries: "行业",
        privacy: "隐私政策",
        terms: "服务条款",
        legal: "法律与数据保护",
        top: "回到顶部"
      },
      shell: { hello: "您好" },
      auth: {
        close: "关闭",
        welcome: "欢迎回来",
        sub: "登录您的 Antcore 工作台",
        google: "使用 Google 继续",
        or: "或使用邮箱和密码",
        email: "邮箱或用户名",
        emailPh: "you@company.com 或用户名",
        pass: "密码",
        new: "新密码",
        newPh: "至少 8 个字符",
        confirm: "确认密码",
        confirmPh: "再输入一次新密码",
        remember: "记住我",
        forgot: "忘记密码？",
        signin: "登录",
        back: "返回登录",
        no: "还没有账号？",
        newTitle: "新密码",
        forgotTitle: "忘记密码",
        resetSub: "请设置至少 8 个字符的密码。",
        forgotSub: "如果这个账号有邮箱，我们会发送链接。链接 30 分钟内有效。",
        send: "发送重置链接",
        save: "保存密码",
        need: "需要填写邮箱或用户名，以及密码。",
        reach: "无法连接到 antcore",
        unexpected: "返回内容异常",
        failed: "请求失败",
        enterAccount: "请输入这个账号的邮箱或用户名。",
        resetSent: "如果该账号有邮箱，重置链接正在发送。",
        short: "密码至少需要 8 个字符。",
        mismatch: "两次输入的密码不一致。",
        updated: "密码已更新。请用新密码登录。",
        idle: "由于一段时间未使用，您已退出登录。",
        gSigning: "正在使用 Google 登录...",
        gNot: "这台服务器尚未设置 Google 登录。",
        gUnknown: "没有 Antcore 工作台使用这个 Google 邮箱。请让管理员邀请它。",
        gDenied: "Google 登录已取消。",
        gFailed: "Google 登录没有完成。请再试一次。"
      }
    }
  };

  function pick(pack, path) {
    var parts = String(path).split(".");
    var node = pack;
    for (var i = 0; i < parts.length; i++) {
      if (node == null) return undefined;
      node = node[parts[i]];
    }
    return node;
  }

  function readLang() {
    try {
      var q = new URLSearchParams(location.search).get("lang");
      if (q === "en" || q === "ms" || q === "zh") return q;
      var saved = localStorage.getItem("antcoreLang");
      if (saved === "en" || saved === "ms" || saved === "zh") return saved;
    } catch (e) {}
    return "en";
  }

  window.LANDING_I18N = copy;
  window.__landingLang = readLang();
  window.landingLang = readLang;
  window.landingT = function () { return copy[window.__landingLang] || copy.en; };
  window.applyLandingLang = function (lang, opts) {
    if (!copy[lang]) lang = "en";
    window.__landingLang = lang;
    try { localStorage.setItem("antcoreLang", lang); } catch (e) {}
    document.documentElement.lang = lang === "zh" ? "zh-Hans" : lang;
    var t = copy[lang];
    document.querySelectorAll("[data-i18n]").forEach(function (el) {
      var value = pick(t, el.getAttribute("data-i18n"));
      if (typeof value === "string") el.textContent = value;
    });
    document.querySelectorAll("[data-i18n-html]").forEach(function (el) {
      var value = pick(t, el.getAttribute("data-i18n-html"));
      if (typeof value === "string") el.innerHTML = value;
    });
    document.querySelectorAll("[data-i18n-placeholder]").forEach(function (el) {
      var value = pick(t, el.getAttribute("data-i18n-placeholder"));
      if (typeof value === "string") el.setAttribute("placeholder", value);
    });
    document.querySelectorAll("[data-i18n-aria]").forEach(function (el) {
      var value = pick(t, el.getAttribute("data-i18n-aria"));
      if (typeof value === "string") el.setAttribute("aria-label", value);
    });
    document.querySelectorAll("[data-i18n-dl]").forEach(function (el) {
      var value = pick(t, el.getAttribute("data-i18n-dl"));
      if (typeof value === "string") el.setAttribute("data-l", value);
    });
    document.querySelectorAll(".langs [data-lang]").forEach(function (btn) {
      var on = btn.getAttribute("data-lang") === lang;
      btn.classList.toggle("on", on);
      btn.setAttribute("aria-pressed", on ? "true" : "false");
    });
    if (opts && opts.repaint && window.paintLandingFeats) window.paintLandingFeats(true);
    if (window.syncLandingFlow) window.syncLandingFlow(t);
    if (window.refreshAuthCopy) window.refreshAuthCopy();
  };
})();
