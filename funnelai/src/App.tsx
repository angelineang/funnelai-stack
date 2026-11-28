import { FormEvent, useEffect, useState } from "react";

type Page =
  | "dashboard"
  | "engine"
  | "funnel"
  | "social"
  | "child"
  | "crm"
  | "market"
  | "analytics"
  | "billing";

type Lang = "en" | "ms";

const copy: Record<Lang, Record<string, string>> = {
  en: {
    login: "Sign in",
    email: "Company email",
    password: "Password",
    enter: "Sign in",
    hint: "Use the email and password stored for your company. Alibaba Cloud hosts the server. Google sign-in is not used.",
    sample: "Sample: billing@demo-clinic.local / demo-clinic",
    dashboard: "Dashboard",
    engine: "AI Engine Hub",
    funnel: "Funnel Builder",
    social: "Social Publisher",
    child: "AI Chatbot & Voice",
    crm: "CRM & Integrations",
    market: "Human Marketplace",
    analytics: "Analytics & Reports",
    billing: "Settings & Billing",
    later: "Later",
    leads: "Prospects",
    actions: "AI actions",
    revenue: "Revenue",
    activity: "Activity",
    schedule: "Schedule post",
    caption: "Caption",
    campaign: "Campaign",
    ask: "Ask the AI child",
    question: "Question",
    send: "Send",
    save: "Save",
    persona: "Persona",
    upload: "Upload a .txt knowledge file",
    checkout: "Start checkout",
    logout: "Leave",
    collapse: "Collapse",
    expand: "Menu",
    when: "Scheduled time",
    media: "Media URL",
    igMedia: "Instagram requires a media URL.",
    posts: "Posts",
    autoPost: "Auto-post",
    autoPostOff: "Auto-post is not live.",
    autoReply: "AI auto-reply",
    autoReplyOff: "Auto-reply is not connected.",
    oneReply: "One reply through the AI child",
    notConnected: "Not connected",
    r1schedule: "R1 schedule",
    inactive: "Inactive",
    active: "Active",
    reach: "Reach",
    ctr: "CTR",
    cost: "Cost",
    noAd: "Reach, CTR, and cost stay 0 until an ad account exists.",
    strategies: "Strategies",
    generate: "Generate new strategy",
    prompt: "Staff prompt",
    notLoaded: "This template is not loaded yet.",
    fromKnowledge: "Loaded from this company's knowledge.",
    staffSaved: "Saved for this company and stage. No model was called and no price was added.",
    noEvents: "No events are stored for this stage.",
    channels: "Channels",
    stageTofu: "TOFU Awareness",
    stageMofu: "MOFU Consideration",
    stageBofu: "BOFU Decision",
    stagePost: "Post-sale Retention",
    stageAdvocacy: "Advocacy Referral",
    groupCrm: "CRM",
    groupChat: "Chat",
    groupAds: "Advertising",
    groupCommerce: "Commerce",
    connect: "Connect",
    connected: "Connected",
    crmNote: "This system is not connected.",
    crmLeads: "WhatsApp leads",
    crmChat: "Same-number chat",
    crmReply: "Staff reply",
    crmResume: "Resume bot",
    crmHandover: "Handover",
    crmPromos: "Verified promotions",
    crmAddPromo: "Add promotion",
    crmTitle: "Title",
    crmDetails: "Details",
    crmStarts: "Starts",
    crmEnds: "Ends",
    crmNoLead: "Select a lead to open the clinic WhatsApp thread.",
    crmBotPaused: "Bot paused — staff continue this chat on the clinic number.",
    funnelIntro: "Beauty & Wellness is the loaded demo. Other templates save the choice and do not add strategies or prices.",
    socialIntro: "Facebook and Instagram are scheduled. TikTok, XHS, LinkedIn, YouTube Shorts, Google Business, and Telegram are saved and not sent.",
    notSent: "Not sent",
    notSentDetail: "Not sent. No provider key is stored, so this network was not called.",
    marketIntro: "Sample people from the client mock. Source: sample. Hire Now saves a request for this company.",
    noPayment: "No payment was taken.",
    hireNow: "Hire Now",
    unavailable: "Currently unavailable",
    hireSaved: "Hire request saved.",
    requests: "Hire requests",
    rating: "Rating",
    skills: "Skills",
    perHour: "/hr",
    spoken: "Spoken follow-ups",
    voiceCold: "Cold re-engagement",
    voicePost: "Post-treatment follow-up",
    voiceWin: "Long-lost win-back",
    placeCall: "Place a call",
    noVoiceKey: "No voice provider key is stored. A call is not sent.",
    videoTitle: "Video title",
    videoPrompt: "Video prompt",
    createVideo: "Save video job",
    videoJobs: "Video jobs",
    videoNote: "Google Veo, Runway, Kling, and Sora have no key. Status stays not connected. No video file is created.",
    crmInbox: "WhatsApp inbox",
    crmInboxIntro: "Customers message the clinic number. Staff reply here through the same Meta number. The bot pauses on handover.",
    selectLead: "Select a lead",
    replyPlaceholder: "Reply as clinic (same WhatsApp number)",
    resumeBot: "Resume bot",
    handoverBadge: "Handover",
    promotions: "Verified promotions",
    promoTitle: "Title",
    promoDetails: "Details",
    promoStarts: "Starts",
    promoEnds: "Ends",
    addPromo: "Add promotion",
    deactivate: "Deactivate",
    noLeads: "No leads yet.",
    leadType: "Type",
    tags: "Tags"
  },
  ms: {
    login: "Log masuk",
    email: "E-mel syarikat",
    password: "Kata laluan",
    enter: "Log masuk",
    hint: "Guna e-mel dan kata laluan syarikat anda. Alibaba Cloud hanya hos pelayan. Log masuk Google tidak digunakan.",
    sample: "Contoh: billing@demo-clinic.local / demo-clinic",
    dashboard: "Papan pemuka",
    engine: "Enjin AI",
    funnel: "Pembina corong",
    social: "Penerbit sosial",
    child: "Chatbot AI & suara",
    crm: "CRM & integrasi",
    market: "Pasaran manusia",
    analytics: "Analitik & laporan",
    billing: "Tetapan & bil",
    later: "Kemudian",
    leads: "Prospek",
    actions: "Tindakan AI",
    revenue: "Hasil",
    activity: "Aktiviti",
    schedule: "Jadual siaran",
    caption: "Kapsyen",
    campaign: "Kempen",
    ask: "Tanya anak AI",
    question: "Soalan",
    send: "Hantar",
    save: "Simpan",
    persona: "Persona",
    upload: "Muat naik fail pengetahuan .txt",
    checkout: "Mula pembayaran",
    logout: "Keluar",
    collapse: "Tutup",
    expand: "Menu",
    when: "Masa jadual",
    media: "URL media",
    igMedia: "Instagram memerlukan URL media.",
    posts: "Siaran",
    autoPost: "Auto-siaran",
    autoPostOff: "Auto-siaran belum hidup.",
    autoReply: "Balasan auto AI",
    autoReplyOff: "Balasan auto tidak disambung.",
    oneReply: "Satu balasan melalui anak AI",
    notConnected: "Tidak disambung",
    r1schedule: "Jadual R1",
    inactive: "Tidak aktif",
    active: "Aktif",
    reach: "Jangkauan",
    ctr: "CTR",
    cost: "Kos",
    noAd: "Jangkauan, CTR, dan kos kekal 0 sehingga akaun iklan wujud.",
    strategies: "Strategi",
    generate: "Jana strategi baharu",
    prompt: "Arahan kakitangan",
    notLoaded: "Templat ini belum dimuatkan.",
    fromKnowledge: "Dimuat dari pengetahuan syarikat ini.",
    staffSaved: "Disimpan untuk syarikat dan peringkat ini. Tiada model dipanggil dan tiada harga ditambah.",
    noEvents: "Tiada peristiwa disimpan untuk peringkat ini.",
    channels: "Saluran",
    stageTofu: "TOFU Kesedaran",
    stageMofu: "MOFU Pertimbangan",
    stageBofu: "BOFU Keputusan",
    stagePost: "Selepas jualan Pengekalan",
    stageAdvocacy: "Advokasi Rujukan",
    groupCrm: "CRM",
    groupChat: "Sembang",
    groupAds: "Iklan",
    groupCommerce: "Dagangan",
    connect: "Sambung",
    connected: "Disambung",
    crmNote: "Sistem ini tidak disambung.",
    funnelIntro: "Kecantikan & kesejahteraan ialah demo yang dimuat. Templat lain menyimpan pilihan dan tidak menambah strategi atau harga.",
    socialIntro: "Facebook dan Instagram dijadualkan. TikTok, XHS, LinkedIn, YouTube Shorts, Google Business, dan Telegram disimpan dan tidak dihantar.",
    notSent: "Tidak dihantar",
    notSentDetail: "Tidak dihantar. Tiada kunci pembekal disimpan, jadi rangkaian ini tidak dipanggil.",
    marketIntro: "Orang contoh dari mock klien. Sumber: sample. Hire Now menyimpan permintaan untuk syarikat ini.",
    noPayment: "Tiada bayaran diambil.",
    hireNow: "Upah sekarang",
    unavailable: "Tidak tersedia",
    hireSaved: "Permintaan upah disimpan.",
    requests: "Permintaan upah",
    rating: "Penilaian",
    skills: "Kemahiran",
    perHour: "/jam",
    spoken: "Susulan yang ditutur",
    voiceCold: "Penglibatan semula prospek sejuk",
    voicePost: "Susulan selepas rawatan",
    voiceWin: "Pelanggan lama yang hilang",
    placeCall: "Buat panggilan",
    noVoiceKey: "Tiada kunci pembekal suara disimpan. Panggilan tidak dihantar.",
    videoTitle: "Tajuk video",
    videoPrompt: "Arahan video",
    createVideo: "Simpan kerja video",
    videoJobs: "Kerja video",
    videoNote: "Google Veo, Runway, Kling, dan Sora tiada kunci. Status kekal tidak disambung. Tiada fail video dicipta.",
    crmInbox: "Peti masuk WhatsApp",
    crmInboxIntro: "Pelanggan mesej nombor klinik. Staf balas di sini melalui nombor Meta yang sama. Bot berhenti semasa serahan.",
    selectLead: "Pilih prospek",
    replyPlaceholder: "Balas sebagai klinik (nombor WhatsApp sama)",
    resumeBot: "Sambung semula bot",
    handoverBadge: "Serahan",
    promotions: "Promosi disahkan",
    promoTitle: "Tajuk",
    promoDetails: "Butiran",
    promoStarts: "Mula",
    promoEnds: "Tamat",
    addPromo: "Tambah promosi",
    deactivate: "Nyahaktif",
    noLeads: "Tiada prospek lagi.",
    leadType: "Jenis",
    tags: "Tag"
  }
};

const nav: { id: Page; key: string; r1: boolean }[] = [
  { id: "dashboard", key: "dashboard", r1: true },
  { id: "engine", key: "engine", r1: true },
  { id: "funnel", key: "funnel", r1: true },
  { id: "social", key: "social", r1: true },
  { id: "child", key: "child", r1: true },
  { id: "crm", key: "crm", r1: true },
  { id: "market", key: "market", r1: true },
  { id: "analytics", key: "analytics", r1: true },
  { id: "billing", key: "billing", r1: true }
];

function NavGlyph({ id }: { id: Page }) {
  const common = {
    className: "h-5 w-5",
    viewBox: "0 0 24 24",
    fill: "none",
    stroke: "currentColor",
    strokeWidth: 1.8,
    strokeLinecap: "round" as const,
    strokeLinejoin: "round" as const,
    "aria-hidden": true as const
  };
  switch (id) {
    case "dashboard":
      return (
        <svg {...common}>
          <rect x="3" y="3" width="7" height="7" rx="1" />
          <rect x="14" y="3" width="7" height="7" rx="1" />
          <rect x="3" y="14" width="7" height="7" rx="1" />
          <rect x="14" y="14" width="7" height="7" rx="1" />
        </svg>
      );
    case "engine":
      return (
        <svg {...common}>
          <circle cx="12" cy="12" r="3" />
          <path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M19.1 4.9 17 7M7 17l-2.1 2.1" />
        </svg>
      );
    case "funnel":
      return (
        <svg {...common}>
          <path d="M3 4h18l-6 8v6l-6 2v-8L3 4z" />
        </svg>
      );
    case "social":
      return (
        <svg {...common}>
          <circle cx="6" cy="12" r="2" />
          <circle cx="16" cy="7" r="2" />
          <circle cx="16" cy="17" r="2" />
          <path d="M8 11.2 14 8.2M8 12.8 14 15.8" />
        </svg>
      );
    case "child":
      return (
        <svg {...common}>
          <path d="M5 6h14v9H8l-3 3V6z" />
        </svg>
      );
    case "crm":
      return (
        <svg {...common}>
          <path d="M10 13a5 5 0 0 0 7.1.1l2-2a5 5 0 0 0-7.1-7.1l-1.1 1.1" />
          <path d="M14 11a5 5 0 0 0-7.1-.1l-2 2a5 5 0 0 0 7.1 7.1l1.1-1.1" />
        </svg>
      );
    case "market":
      return (
        <svg {...common}>
          <circle cx="9" cy="8" r="2.5" />
          <circle cx="16" cy="9" r="2" />
          <path d="M4 18c.6-2.5 2.5-4 5-4s4.4 1.5 5 4M14 14c1.6 0 3 .8 3.6 2.5" />
        </svg>
      );
    case "analytics":
      return (
        <svg {...common}>
          <path d="M4 19V5M4 19h16" />
          <path d="M8 16v-4M12 16V8M16 16v-6" />
        </svg>
      );
    case "billing":
      return (
        <svg {...common}>
          <rect x="3" y="6" width="18" height="12" rx="2" />
          <path d="M3 10h18" />
        </svg>
      );
  }
}

function MenuGlyph() {
  return (
    <span className="flex flex-col gap-1" aria-hidden="true">
      <span className="block h-0.5 w-4 bg-current" />
      <span className="block h-0.5 w-4 bg-current" />
      <span className="block h-0.5 w-4 bg-current" />
    </span>
  );
}

async function api(path: string, options?: RequestInit) {
  const response = await fetch(path, options);
  const text = await response.text();
  let body: any = {};
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      if (!response.ok) {
        throw new Error(response.statusText || "Request failed");
      }
      throw new Error("Unexpected response");
    }
  }
  if (!response.ok) {
    throw new Error(body.message || body.error || response.statusText || "Request failed");
  }
  return body;
}

export default function App() {
  const [lang, setLang] = useState<Lang>("en");
  const [company, setCompany] = useState(sessionStorage.getItem("company") || "");
  const [companyName, setCompanyName] = useState(sessionStorage.getItem("companyName") || "");
  const [page, setPage] = useState<Page>("dashboard");
  const [navOpen, setNavOpen] = useState(() => window.matchMedia("(min-width: 768px)").matches);
  const t = copy[lang];

  function choosePage(id: Page) {
    setPage(id);
    if (window.innerWidth < 768) setNavOpen(false);
  }

  function leave() {
    sessionStorage.removeItem("company");
    sessionStorage.removeItem("companyName");
    setCompany("");
    setCompanyName("");
  }

  if (!company) {
    return <Login lang={lang} setLang={setLang} t={t} onIn={(code, name) => { setCompany(code); setCompanyName(name); }} />;
  }

  const itemClass = (id: Page, collapsed: boolean) =>
    `mb-1 rounded text-sm ${collapsed ? "flex w-10 items-center justify-center py-2" : "block w-full break-words px-3 py-2 text-left"} ${
      page === id ? "bg-teal-900 text-white" : "text-slate-300 hover:bg-slate-900"
    }`;

  return (
    <div className="flex min-h-screen">
      {navOpen && (
        <button
          type="button"
          className="fixed inset-0 z-30 bg-black/60 md:hidden"
          aria-label={t.collapse}
          onClick={() => setNavOpen(false)}
        />
      )}
      <aside
        className={
          navOpen
            ? "fixed inset-y-0 left-0 z-40 flex w-60 shrink-0 flex-col border-r border-slate-800 bg-slate-950 p-4 md:static md:z-auto"
            : "sticky top-0 z-20 flex h-screen w-14 shrink-0 flex-col items-center self-start border-r border-slate-800 bg-slate-950 py-3"
        }
      >
        {navOpen ? (
          <>
            <div className="mb-6 flex shrink-0 items-center justify-between gap-2">
              <div className="text-lg font-semibold text-teal-300">FunnelAI</div>
              <button
                type="button"
                className="rounded bg-slate-800 px-2 py-1 text-xs"
                aria-expanded={true}
                aria-label={t.collapse}
                onClick={() => setNavOpen(false)}
              >
                {t.collapse}
              </button>
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto">
              <div className="mb-4 break-words text-xs text-slate-400">{companyName || company}</div>
              {nav.map((item) => (
                <button key={item.id} type="button" className={itemClass(item.id, false)} onClick={() => choosePage(item.id)}>
                  {t[item.key]}
                  {!item.r1 && <span className="ml-2 text-xs text-amber-300">{t.later}</span>}
                </button>
              ))}
              <div className="mt-6 flex gap-2">
                <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs" onClick={() => setLang("en")}>EN</button>
                <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs" onClick={() => setLang("ms")}>BM</button>
              </div>
              <button type="button" className="mt-4 text-left text-xs text-slate-400" onClick={leave}>
                {t.logout}
              </button>
            </div>
          </>
        ) : (
          <>
            <button
              type="button"
              className="mb-3 flex h-10 w-10 shrink-0 items-center justify-center rounded bg-slate-800 text-slate-100"
              aria-expanded={false}
              aria-label={t.expand}
              onClick={() => setNavOpen(true)}
            >
              <MenuGlyph />
            </button>
            <div className="flex min-h-0 w-full flex-1 flex-col items-center overflow-y-auto">
              {nav.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={itemClass(item.id, true)}
                  aria-label={t[item.key]}
                  title={t[item.key]}
                  onClick={() => choosePage(item.id)}
                >
                  <NavGlyph id={item.id} />
                </button>
              ))}
              <div className="mt-4 flex flex-col gap-1">
                <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs" onClick={() => setLang("en")}>EN</button>
                <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs" onClick={() => setLang("ms")}>BM</button>
              </div>
              <button type="button" className="mt-3 w-10 break-words text-center text-xs leading-tight text-slate-400" aria-label={t.logout} title={t.logout} onClick={leave}>
                {t.logout}
              </button>
            </div>
          </>
        )}
      </aside>
      <main className="min-w-0 flex-1 p-4 md:p-6">
        {page === "dashboard" && <Dashboard company={company} t={t} />}
        {page === "engine" && <EngineHub company={company} t={t} />}
        {page === "funnel" && <FunnelBuilder company={company} t={t} lang={lang} />}
        {page === "social" && <Social company={company} t={t} lang={lang} />}
        {page === "child" && <Child company={company} t={t} />}
        {page === "crm" && <Crm company={company} t={t} />}
        {page === "market" && <Marketplace company={company} t={t} />}
        {page === "analytics" && <Analytics company={company} t={t} />}
        {page === "billing" && <Billing company={company} t={t} />}
      </main>
    </div>
  );
}

function Login({ t, onIn, lang, setLang }: { t: Record<string, string>; onIn: (code: string, name: string) => void; lang: Lang; setLang: (l: Lang) => void }) {
  const [email, setEmail] = useState("billing@demo-clinic.local");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError("");
    try {
      const session = await api("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email, password })
      });
      sessionStorage.setItem("company", session.company);
      sessionStorage.setItem("companyName", session.name || "");
      onIn(session.company, session.name || "");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot reach antcore");
    }
  }

  return (
    <form onSubmit={submit} className="mx-auto mt-24 max-w-md rounded-xl border border-slate-800 bg-slate-950 p-6">
      <div className="text-lg font-semibold text-teal-300">FunnelAI</div>
      <h1 className="mt-4 text-xl font-semibold">{t.login}</h1>
      <p className="mt-2 text-sm text-slate-400">{t.hint}</p>
      <label className="mt-4 block text-sm">{t.email}</label>
      <input className="mt-1 w-full rounded bg-slate-900 p-2" type="email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} />
      <label className="mt-3 block text-sm">{t.password}</label>
      <input className="mt-1 w-full rounded bg-slate-900 p-2" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <div className="mt-4 flex gap-2">
        <button className="rounded bg-emerald-400 px-4 py-2 font-medium text-slate-950" type="submit">{t.enter}</button>
        <button type="button" className="rounded bg-slate-800 px-3" onClick={() => setLang(lang === "en" ? "ms" : "en")}>{lang === "en" ? "BM" : "EN"}</button>
      </div>
      <p className="mt-4 text-xs text-slate-500">{t.sample}</p>
    </form>
  );
}

function Dashboard({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  useEffect(() => {
    api("/api/dashboard/" + company).then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);
  if (error) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;
  const counts = data.funnel?.counts || {};
  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.dashboard}</h1>
      <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-3">
        <Card label={t.leads} value={data.leadCount} />
        <Card label={t.actions} value={data.aiActions} />
        <Card label={t.revenue} value={data.revenue} />
      </div>
      <div className="mt-4 grid grid-cols-2 gap-2 text-sm md:grid-cols-5">
        {Object.keys(counts).map((step) => (
          <div key={step} className="min-w-0 break-words rounded bg-slate-900 p-3">{step}<div className="text-lg">{counts[step]}</div></div>
        ))}
      </div>
      <h2 className="mt-6 text-lg">{t.activity}</h2>
      <ul className="mt-2 w-full space-y-2 text-sm">
        {(data.activity || []).map((row: any, i: number) => (
          <li key={i} className="w-full break-words rounded bg-slate-900 p-3">{row.type} · {row.who || "—"} · {row.text || ""}</li>
        ))}
      </ul>
    </section>
  );
}

const platformLabel: Record<string, string> = {
  facebook: "Facebook",
  instagram: "Instagram",
  tiktok: "TikTok",
  xhs: "XHS / Redbook",
  telegram: "Telegram",
  "facebook-groups": "Facebook Groups",
  linkedin: "LinkedIn",
  x: "X",
  "youtube-shorts": "YouTube Shorts",
  "google-business": "Google Business"
};

const fallbackPlatforms = [
  { id: "facebook", code: "FACEBOOK", state: "r1-schedule", schedulable: true, recordOnly: false },
  { id: "instagram", code: "INSTAGRAM", state: "r1-schedule", schedulable: true, recordOnly: false },
  { id: "tiktok", code: "TIKTOK", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "xhs", code: "XHS", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "telegram", code: "TELEGRAM", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "facebook-groups", code: "FACEBOOK_GROUPS", state: "not-connected", schedulable: false, recordOnly: false },
  { id: "linkedin", code: "LINKEDIN", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "x", code: "X", state: "not-connected", schedulable: false, recordOnly: false },
  { id: "youtube-shorts", code: "YOUTUBE_SHORTS", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "google-business", code: "GOOGLE_BUSINESS", state: "not-connected", schedulable: true, recordOnly: true }
];

function Social({ company, t, lang }: { company: string; t: Record<string, string>; lang: Lang }) {
  const [caption, setCaption] = useState("");
  const [campaign, setCampaign] = useState("");
  const [platform, setPlatform] = useState("FACEBOOK");
  const [scheduledAt, setScheduledAt] = useState("");
  const [mediaUrl, setMediaUrl] = useState("");
  const [locale, setLocale] = useState(lang === "ms" ? "ms" : "en");
  const [posts, setPosts] = useState<any[]>([]);
  const [platforms, setPlatforms] = useState<any[]>(fallbackPlatforms);
  const [replyText, setReplyText] = useState("");
  const [reply, setReply] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const days = lang === "ms" ? ["Isn", "Sel", "Rab", "Kha", "Jum", "Sab", "Ahd"] : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

  async function load() {
    const body = await api("/api/social/" + company);
    setPosts(body.posts || []);
    if (body.platforms && body.platforms.some((row: any) => row.code)) setPlatforms(body.platforms);
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, [company]);

  async function schedule(event: FormEvent) {
    event.preventDefault();
    setError("");
    if (platform === "INSTAGRAM" && !mediaUrl.trim()) {
      setError(t.igMedia);
      return;
    }
    try {
      const payload: Record<string, string> = {
        tenantCode: company,
        platform,
        caption,
        campaign,
        locale
      };
      if (mediaUrl.trim()) payload.mediaUrl = mediaUrl.trim();
      if (scheduledAt) payload.scheduledAt = new Date(scheduledAt).toISOString();
      const saved = await api("/api/social/schedule", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      if (saved.status === "NOT_SENT") setNote(t.notSentDetail);
      setCaption("");
      setMediaUrl("");
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Schedule failed");
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.social}</h1>
      <p className="mt-1 text-sm text-slate-400">{t.socialIntro}</p>
      <div className="mt-4 grid gap-4 lg:grid-cols-2">
        <form onSubmit={schedule} className="space-y-2">
          <select className="w-full rounded bg-slate-900 p-2" value={platform} onChange={(e) => setPlatform(e.target.value)}>
            {platforms.filter((row) => row.schedulable !== false && row.code).map((row) => (
              <option key={row.code} value={row.code}>{platformLabel[row.id] || row.id}</option>
            ))}
          </select>
          <label className="block text-sm">{t.when}</label>
          <input className="w-full rounded bg-slate-900 p-2" type="datetime-local" value={scheduledAt} onChange={(e) => setScheduledAt(e.target.value)} />
          <label className="block text-sm">{t.media}{platform === "INSTAGRAM" ? " *" : ""}</label>
          <input className="w-full rounded bg-slate-900 p-2" placeholder="https://" value={mediaUrl} onChange={(e) => setMediaUrl(e.target.value)} />
          <select className="w-full rounded bg-slate-900 p-2" value={locale} onChange={(e) => setLocale(e.target.value)}>
            <option value="en">EN</option>
            <option value="ms">BM</option>
          </select>
          <input className="w-full rounded bg-slate-900 p-2" placeholder={t.campaign} value={campaign} onChange={(e) => setCampaign(e.target.value)} />
          <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.caption} value={caption} onChange={(e) => setCaption(e.target.value)} />
          <button className="rounded bg-teal-600 px-4 py-2">{t.schedule}</button>
        </form>
        <div>
          <h2 className="text-sm text-slate-300">Platforms</h2>
          <ul className="mt-2 space-y-2 text-sm">
            {platforms.map((row) => (
              <li key={row.id} className="flex items-center justify-between rounded bg-slate-900 px-3 py-2">
                <span>{platformLabel[row.id] || row.id}</span>
                {row.state === "r1-schedule" ? (
                  <span className="text-xs text-teal-300">{t.r1schedule}</span>
                ) : row.recordOnly ? (
                  <span className="text-xs text-amber-200">{t.notSent}</span>
                ) : (
                  <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs" onClick={() => setNote((platformLabel[row.id] || row.id) + " — " + t.notConnected)}>
                    {t.connect}
                  </button>
                )}
              </li>
            ))}
          </ul>
          {note && <p className="mt-2 text-sm text-slate-300">{note}</p>}
        </div>
      </div>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <h2 className="mt-6 text-lg">{t.posts}</h2>
      <ul className="mt-2 space-y-2 text-sm">
        {posts.map((post) => (
          <li key={post.id} className="rounded bg-slate-900 p-3">
            <div>{post.platform} · {post.status === "NOT_SENT" ? t.notSent : (post.status || "").toLowerCase()} · {post.scheduledAt || "—"} · {post.utmCampaign || "—"}</div>
            {post.mediaUrl && <div className="text-slate-400">{post.mediaUrl}</div>}
            {post.status === "NOT_SENT" && <div className="text-amber-200">{t.notSentDetail}</div>}
            {post.status !== "NOT_SENT" && post.errorMessage && <div className="text-red-300">{post.errorMessage}</div>}
          </li>
        ))}
        {posts.length === 0 && <li className="text-slate-500">0</li>}
      </ul>
      <h2 className="mt-6 text-lg">{t.autoPost}</h2>
      <p className="text-sm text-slate-400">{t.autoPostOff}</p>
      <div className="mt-2 grid grid-cols-7 gap-2 text-center text-xs text-slate-500">
        {days.map((day) => (
          <div key={day} className="rounded bg-slate-900 p-2">{day}<div>{t.inactive}</div></div>
        ))}
      </div>
      <h2 className="mt-6 text-lg">{t.autoReply}</h2>
      <p className="text-sm text-slate-400">{t.autoReplyOff}</p>
      <form
        className="mt-4 max-w-xl space-y-2"
        onSubmit={async (event) => {
          event.preventDefault();
          const body = await api("/api/social/reply", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ tenantCode: company, platform, text: replyText })
          });
          setReply(body.answer || "");
        }}
      >
        <p className="text-sm text-slate-400">{t.oneReply}</p>
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder="Comment or DM" value={replyText} onChange={(e) => setReplyText(e.target.value)} />
        <button className="rounded bg-slate-700 px-4 py-2">{t.send}</button>
        {reply && <p className="rounded bg-slate-900 p-3">{reply}</p>}
      </form>
    </section>
  );
}

function Child({ company, t }: { company: string; t: Record<string, string> }) {
  const [child, setChild] = useState<any>(null);
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [callNote, setCallNote] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    api("/api/child/" + company).then(setChild).catch((err) => setError(String(err.message || err)));
  }, [company]);

  if (!child) return error ? <p className="text-red-300">{error}</p> : <p>Loading…</p>;

  async function save(event: FormEvent) {
    event.preventDefault();
    const saved = await api("/api/child/" + company, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        persona: child.persona,
        qualify: String(child.qualify),
        book: String(child.book),
        followUp: String(child.followUp),
        handoff: String(child.handoff),
        voiceCold: String(!!child.voiceCold),
        voicePostTreatment: String(!!child.voicePostTreatment),
        voiceWinBack: String(!!child.voiceWinBack)
      })
    });
    setChild(saved);
  }

  return (
    <section className="grid gap-6 md:grid-cols-2">
      <form onSubmit={save} className="space-y-2">
        <h1 className="text-2xl font-semibold">{t.child}</h1>
        <p className="text-sm text-slate-400">{t.noVoiceKey}</p>
        <label className="block text-sm">{t.persona}</label>
        <textarea className="h-28 w-full rounded bg-slate-900 p-2" value={child.persona || ""} onChange={(e) => setChild({ ...child, persona: e.target.value })} />
        {(["qualify", "book", "followUp", "handoff"] as const).map((skill) => (
          <label key={skill} className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={!!child[skill]} onChange={(e) => setChild({ ...child, [skill]: e.target.checked })} />
            {skill}
          </label>
        ))}
        <h2 className="pt-2 text-sm">{t.spoken}</h2>
        {([
          ["voiceCold", t.voiceCold],
          ["voicePostTreatment", t.voicePost],
          ["voiceWinBack", t.voiceWin]
        ] as const).map(([key, label]) => (
          <label key={key} className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={!!child[key]} onChange={(e) => setChild({ ...child, [key]: e.target.checked })} />
            {label}
          </label>
        ))}
        <button className="rounded bg-teal-600 px-4 py-2" type="submit">{t.save}</button>
        <button
          className="ml-2 rounded bg-slate-700 px-4 py-2"
          type="button"
          onClick={async () => {
            const body = await api("/api/voice/" + company + "/call", { method: "POST" });
            setCallNote(body.sent ? "" : t.noVoiceKey);
          }}
        >
          {t.placeCall}
        </button>
        {callNote && <p className="text-sm text-amber-200">{callNote}</p>}
      </form>
      <form
        className="space-y-2"
        onSubmit={async (event) => {
          event.preventDefault();
          const body = await api("/api/ask", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ tenantCode: company, waUser: "60110001111", question })
          });
          setAnswer((body.emotion ? "[" + body.emotion + "] " : "") + (body.answer || ""));
        }}
      >
        <h2 className="text-lg">{t.ask}</h2>
        <textarea className="h-28 w-full rounded bg-slate-900 p-2" placeholder={t.question} value={question} onChange={(e) => setQuestion(e.target.value)} />
        <button className="rounded bg-slate-700 px-4 py-2">{t.send}</button>
        {answer && <p className="rounded bg-slate-900 p-3 text-sm">{answer}</p>}
        <label className="mt-4 block text-sm">{t.upload}</label>
        <input
          type="file"
          accept=".txt"
          onChange={async (event) => {
            const file = event.target.files?.[0];
            if (!file) return;
            const form = new FormData();
            form.set("tenantCode", company);
            form.set("title", file.name);
            form.set("file", file);
            await api("/api/ingest/file", { method: "POST", body: form });
          }}
        />
      </form>
    </section>
  );
}

function Analytics({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  useEffect(() => {
    api("/api/analytics/" + company).then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);
  if (error) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;
  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.analytics}</h1>
      <div className="mt-4 grid grid-cols-4 gap-3">
        <Card label="Impressions" value={data.impressions} />
        <Card label="Clicks" value={data.clicks} />
        <Card label={t.leads} value={data.leadCount} />
        <Card label={t.revenue} value={data.revenue} />
      </div>
      <p className="mt-4 text-sm text-slate-400">{data.note}</p>
    </section>
  );
}

function Billing({ company, t }: { company: string; t: Record<string, string> }) {
  const [status, setStatus] = useState<any>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const plans = [
    { id: "STARTER", price: "$79" },
    { id: "GROWTH", price: "$199" },
    { id: "AGENCY", price: "$499" }
  ];
  useEffect(() => {
    const sessionId = new URLSearchParams(window.location.search).get("session_id");
    if (!sessionId) {
      api("/api/billing/" + company).then(setStatus).catch((err) => setError(String(err.message || err)));
      return;
    }
    api("/api/billing/confirm?session_id=" + encodeURIComponent(sessionId))
      .then((body) => {
        setMessage(body.message || "Plan is active.");
        setStatus(body);
        window.history.replaceState({}, "", window.location.pathname);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Checkout confirm failed"));
  }, [company]);

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.billing}</h1>
      {status && <p className="mt-2 text-sm text-slate-300">Current: {status.plan} · {status.status} · bot {status.botAllowed ? "on" : "off"}</p>}
      <div className="mt-4 grid gap-3 md:grid-cols-3">
        {plans.map((plan) => (
          <button
            key={plan.id}
            type="button"
            className="rounded border border-slate-700 bg-slate-900 p-4 text-left"
            onClick={async () => {
              setMessage("");
              setError("");
              try {
                const body = await api("/api/billing/checkout", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ tenantCode: company, plan: plan.id })
                });
                if (body.checkoutUrl) {
                  window.location.href = body.checkoutUrl;
                  return;
                }
                setMessage(body.message || `${plan.id} is active for 30 days. No card was charged.`);
                setStatus(await api("/api/billing/" + company));
              } catch (err) {
                setError(err instanceof Error ? err.message : "Checkout failed");
              }
            }}
          >
            <div className="text-lg">{plan.id}</div>
            <div className="text-teal-300">{plan.price}/mo</div>
          </button>
        ))}
      </div>
      {message && <p className="mt-4 text-sm text-emerald-300">{message}</p>}
      {error && <p className="mt-4 text-sm text-red-300">{error}</p>}
    </section>
  );
}

function EngineHub({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [picking, setPicking] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [videoTitle, setVideoTitle] = useState("");
  const [videoPrompt, setVideoPrompt] = useState("");
  const [jobs, setJobs] = useState<any[]>([]);

  useEffect(() => {
    api("/api/engines/" + company).then(setData).catch((err) => setError(String(err.message || err)));
    api("/api/video/" + company).then((body) => setJobs(body.jobs || [])).catch(() => setJobs([]));
  }, [company]);

  async function assign(role: string, engineId: string) {
    setError("");
    setNote("");
    try {
      const next = await api("/api/engines/" + company, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ role, engineId })
      });
      setData(next);
      setPicking("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot change engine");
    }
  }

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const engines = data.engines || [];

  return (
    <section>
      <h1 className="text-2xl font-semibold">AI Engine Hub</h1>
      <p className="mt-1 text-sm text-slate-400">Bring your own AI and assign it to a layer. OpenAI is the live engine. Video and voice engines are listed and stay unconnected.</p>
      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">Your AI stack</h2>
        <div className="mt-3 grid gap-3 md:grid-cols-3">
          {(data.roles || []).map((role: any) => {
            const choices = engines.filter((engine: any) => engine.group === role.group && engine.connected);
            return (
              <div key={role.id} className="rounded-lg border border-slate-800 bg-[#101626] p-3">
                <div className="text-xs uppercase tracking-wide text-slate-500">{role.label}</div>
                <div className="mt-2 text-emerald-300">{role.engineName || "None connected"}</div>
                <p className="mt-1 text-xs text-slate-400">{role.blurb}</p>
                <button className="mt-3 text-xs text-emerald-400" type="button" onClick={() => setPicking(picking === role.id ? "" : role.id)}>
                  Change engine
                </button>
                {picking === role.id && (
                  <div className="mt-2 space-y-1">
                    {choices.length === 0 && <p className="text-xs text-slate-500">No connected engine for this layer.</p>}
                    {choices.map((engine: any) => (
                      <button key={engine.id} type="button" className="block w-full rounded bg-slate-900 px-2 py-1 text-left text-xs" onClick={() => assign(role.id, engine.id)}>
                        {engine.name}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>
      <div className="mt-4 grid gap-3 lg:grid-cols-2">
        <EngineList title="LLM engines" engines={engines.filter((engine: any) => engine.group === "llm")} onConnect={setNote} />
        <div className="space-y-3">
          <EngineList title="Video generation engines" engines={engines.filter((engine: any) => engine.group === "video")} onConnect={setNote} />
          <EngineList title="Voice & audio engines" engines={engines.filter((engine: any) => engine.group === "voice")} onConnect={setNote} />
        </div>
      </div>
      <form
        className="mt-4 max-w-xl space-y-2"
        onSubmit={async (event) => {
          event.preventDefault();
          setError("");
          try {
            const saved = await api("/api/video", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ tenantCode: company, title: videoTitle, prompt: videoPrompt })
            });
            setJobs((rows) => [saved, ...rows.filter((row) => row.id !== saved.id)]);
            setVideoTitle("");
            setVideoPrompt("");
            setNote(t.videoNote);
          } catch (err) {
            setError(err instanceof Error ? err.message : "Cannot save video job");
          }
        }}
      >
        <h2 className="text-lg">{t.videoJobs}</h2>
        <p className="text-sm text-slate-400">{t.videoNote}</p>
        <input className="w-full rounded bg-slate-900 p-2" placeholder={t.videoTitle} value={videoTitle} onChange={(e) => setVideoTitle(e.target.value)} />
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.videoPrompt} value={videoPrompt} onChange={(e) => setVideoPrompt(e.target.value)} />
        <button className="rounded bg-teal-600 px-4 py-2" type="submit">{t.createVideo}</button>
      </form>
      <ul className="mt-3 max-w-xl space-y-2 text-sm">
        {jobs.map((job) => (
          <li key={job.id} className="rounded bg-slate-900 p-3">
            <div>{job.title}</div>
            <div className="text-slate-400">{job.prompt}</div>
            <div className="text-amber-200">{t.notConnected}</div>
          </li>
        ))}
        {jobs.length === 0 && <li className="text-slate-500">0</li>}
      </ul>
      {note && <p className="mt-3 text-sm text-slate-300">{note}</p>}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
    </section>
  );
}

function EngineList({ title, engines, onConnect }: { title: string; engines: any[]; onConnect: (note: string) => void }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-950 p-4">
      <h2 className="text-sm text-slate-300">{title}</h2>
      <ul className="mt-3 space-y-2">
        {engines.map((engine) => (
          <li key={engine.id} className="flex items-center justify-between rounded-lg border border-slate-800 bg-[#101626] px-3 py-2 text-sm">
            <div>
              <div>{engine.name}</div>
              <div className="text-xs text-slate-500">{engine.vendor}</div>
            </div>
            {engine.connected ? (
              <span className="text-xs text-emerald-400">Connected</span>
            ) : (
              <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs text-slate-300" onClick={() => onConnect(engine.name + " is not connected. " + engine.note + ".")}>
                Connect
              </button>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

const stageKey: Record<string, string> = {
  TOFU: "stageTofu",
  MOFU: "stageMofu",
  BOFU: "stageBofu",
  POST: "stagePost",
  ADVOCACY: "stageAdvocacy"
};

const templateBm: Record<string, string> = {
  beauty: "Kecantikan & kesejahteraan",
  fnb: "F&B / Restoran",
  healthcare: "Penjagaan kesihatan / Pergigian",
  education: "Pendidikan / Tuisyen",
  realestate: "Hartanah",
  ecommerce: "E-dagang",
  automotive: "Automotif",
  professional: "Perkhidmatan profesional"
};

const channelLabel: Record<string, string> = {
  whatsapp: "WhatsApp",
  facebook: "Facebook",
  instagram: "Instagram",
  tiktok: "TikTok",
  xhs: "XHS / Redbook",
  telegram: "Telegram",
  linkedin: "LinkedIn",
  youtube: "YouTube",
  "google-business": "Google Business"
};

function FunnelBuilder({ company, t, lang }: { company: string; t: Record<string, string>; lang: Lang }) {
  const [data, setData] = useState<any>(null);
  const [stage, setStage] = useState("TOFU");
  const [prompt, setPrompt] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    api("/api/funnel/" + company + "/builder").then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const selected = (data.stages || []).find((row: any) => row.id === stage) || data.stages?.[0];
  const staff = (data.strategies || []).filter((row: any) => row.stage === stage && row.template === data.template);

  async function chooseTemplate(template: string) {
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/template", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ template })
      }));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save template");
    }
  }

  async function generate(event: FormEvent) {
    event.preventDefault();
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/strategy", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ stage, prompt })
      }));
      setPrompt("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save strategy");
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.funnel}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.funnelIntro}</p>
      <label className="mt-4 block text-sm">Template</label>
      <select
        className="mt-1 rounded bg-slate-900 p-2"
        value={data.template}
        onChange={(e) => chooseTemplate(e.target.value)}
      >
        {(data.templates || []).map((row: any) => (
          <option key={row.id} value={row.id}>{lang === "ms" ? (templateBm[row.id] || row.name) : row.name}</option>
        ))}
      </select>
      {!data.loaded && (
        <p className="mt-2 text-sm text-amber-200">{data.templateName}. {t.notLoaded}</p>
      )}
      <div className="mt-4 flex flex-wrap gap-2">
        {(data.stages || []).map((row: any) => (
          <button
            key={row.id}
            type="button"
            className={`rounded px-3 py-2 text-sm ${stage === row.id ? "bg-teal-800" : "bg-slate-900"}`}
            onClick={() => setStage(row.id)}
          >
            {t[stageKey[row.id]] || row.id}
          </button>
        ))}
      </div>
      {selected && (
        <div className="mt-4 grid grid-cols-2 gap-2 text-sm md:grid-cols-4">
          {(selected.events || []).map((event: any) => (
            <div key={event.step} className="rounded bg-slate-900 p-3">{event.step}<div className="text-lg">{event.count}</div></div>
          ))}
          {!selected.recorded && <div className="rounded bg-slate-900 p-3 md:col-span-2">{t.noEvents}</div>}
          <div className="rounded bg-slate-900 p-3">{t.reach}<div className="text-lg">{selected.reach}</div></div>
          <div className="rounded bg-slate-900 p-3">{t.ctr}<div className="text-lg">{selected.ctr}</div></div>
          <div className="rounded bg-slate-900 p-3">{t.cost}<div className="text-lg">{selected.cost}</div></div>
        </div>
      )}
      <p className="mt-2 text-xs text-slate-500">{t.noAd}</p>
      <h2 className="mt-6 text-lg">{t.strategies}</h2>
      {data.loaded && (
        <ul className="mt-2 space-y-2 text-sm">
          {(data.knowledge || []).map((row: any) => (
            <li key={row.title} className="rounded bg-slate-900 p-3">
              <div>{row.title}</div>
              <div className="text-xs text-slate-400">{t.fromKnowledge}</div>
            </li>
          ))}
          {(data.knowledge || []).length === 0 && <li className="text-slate-500">0</li>}
        </ul>
      )}
      <ul className="mt-2 space-y-2 text-sm">
        {staff.map((row: any, index: number) => (
          <li key={index} className="rounded bg-slate-900 p-3">
            <div>{row.title}</div>
            <div className="text-xs text-slate-400">{t.staffSaved}</div>
          </li>
        ))}
      </ul>
      <form onSubmit={generate} className="mt-4 max-w-xl space-y-2">
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.prompt} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
        <button className="rounded bg-teal-600 px-4 py-2">{t.generate}</button>
      </form>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <h2 className="mt-6 text-lg">{t.channels}</h2>
      <ul className="mt-2 space-y-2 text-sm">
        {(data.channels || []).map((row: any) => (
          <li key={row.id} className="flex justify-between rounded bg-slate-900 px-3 py-2">
            <span>{channelLabel[row.id] || row.id}</span>
            <span className={row.active ? "text-teal-300" : "text-slate-500"}>{row.active ? t.active : t.inactive}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Crm({ company, t }: { company: string; t: Record<string, string> }) {
  const [leads, setLeads] = useState<any[]>([]);
  const [selected, setSelected] = useState<any>(null);
  const [messages, setMessages] = useState<any[]>([]);
  const [reply, setReply] = useState("");
  const [promos, setPromos] = useState<any[]>([]);
  const [promoForm, setPromoForm] = useState({ title: "", details: "", startsOn: "", endsOn: "" });
  const [error, setError] = useState("");
  const [note, setNote] = useState("");

  async function loadLeads() {
    const data = await api("/api/leads/" + company);
    setLeads(data.leads || []);
  }
  async function loadPromos() {
    const data = await api("/api/promotions/" + company);
    setPromos(data.promotions || []);
  }
  async function loadInbox(waUser: string) {
    const data = await api("/api/inbox/" + company + "?waUser=" + encodeURIComponent(waUser));
    setMessages(data.messages || []);
  }

  useEffect(() => {
    Promise.all([loadLeads(), loadPromos()]).catch((err) => setError(String(err.message || err)));
  }, [company]);

  async function chooseLead(lead: any) {
    setSelected(lead);
    setError("");
    try {
      await loadInbox(lead.waUser);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }

  async function sendReply() {
    if (!selected || !reply.trim()) return;
    setError("");
    try {
      await api("/api/inbox/" + company + "/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selected.waUser, text: reply.trim() })
      });
      setReply("");
      await loadInbox(selected.waUser);
      await loadLeads();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }

  async function resumeBot() {
    if (!selected) return;
    setError("");
    try {
      const lead = await api("/api/inbox/" + company + "/handover/clear", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selected.waUser })
      });
      setSelected({ ...selected, ...lead });
      await loadLeads();
      setNote(t.resumeBot);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }

  async function addPromo() {
    if (!promoForm.title.trim()) return;
    setError("");
    try {
      await api("/api/promotions/" + company, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(promoForm)
      });
      setPromoForm({ title: "", details: "", startsOn: "", endsOn: "" });
      await loadPromos();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }

  async function deactivatePromo(id: number) {
    setError("");
    try {
      await api("/api/promotions/" + company + "/" + id, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ active: false })
      });
      await loadPromos();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.crm}</h1>
      <p className="mt-1 text-sm text-slate-400">{t.crmInboxIntro}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 grid gap-4 xl:grid-cols-3">
        <div className="rounded-xl border border-slate-800 bg-slate-950 p-4">
          <h2 className="text-sm text-slate-300">{t.leads}</h2>
          <ul className="mt-3 max-h-[28rem] space-y-2 overflow-y-auto text-sm">
            {leads.length === 0 && <li className="text-slate-500">{t.noLeads}</li>}
            {leads.map((lead) => (
              <li key={lead.waUser}>
                <button
                  type="button"
                  className={"w-full rounded px-3 py-2 text-left " + (selected?.waUser === lead.waUser ? "bg-slate-800" : "bg-slate-900")}
                  onClick={() => chooseLead(lead)}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-medium">{lead.name || lead.waUser}</span>
                    {lead.handover && <span className="rounded bg-amber-500/20 px-2 py-0.5 text-xs text-amber-300">{t.handoverBadge}</span>}
                  </div>
                  <div className="mt-1 text-xs text-slate-400">{t.leadType}: {lead.leadType || "—"} · {lead.status}</div>
                  {(lead.tags || []).length > 0 && (
                    <div className="mt-1 flex flex-wrap gap-1">
                      {(lead.tags || []).map((tag: string) => (
                        <span key={tag} className="rounded bg-slate-800 px-1.5 py-0.5 text-[10px] text-slate-300">{tag}</span>
                      ))}
                    </div>
                  )}
                </button>
              </li>
            ))}
          </ul>
        </div>

        <div className="rounded-xl border border-slate-800 bg-slate-950 p-4 xl:col-span-2">
          <h2 className="text-sm text-slate-300">{t.crmInbox}</h2>
          {!selected ? (
            <p className="mt-3 text-sm text-slate-500">{t.selectLead}</p>
          ) : (
            <>
              <div className="mt-2 flex flex-wrap items-center gap-2 text-sm">
                <span>{selected.name || selected.waUser}</span>
                {selected.handover && <span className="rounded bg-amber-500/20 px-2 py-0.5 text-xs text-amber-300">{t.handoverBadge}: {selected.handoverReason || "—"}</span>}
                {selected.handover && (
                  <button type="button" className="rounded bg-emerald-400 px-2 py-1 text-xs font-medium text-slate-950" onClick={resumeBot}>
                    {t.resumeBot}
                  </button>
                )}
              </div>
              <div className="mt-3 max-h-72 space-y-2 overflow-y-auto rounded bg-slate-900 p-3 text-sm">
                {messages.map((m) => (
                  <div key={m.id} className="border-b border-slate-800 pb-2 last:border-0">
                    {m.question && m.question !== "[staff]" && <div className="text-slate-300">Customer: {m.question}</div>}
                    {m.answer && <div className={m.staff ? "text-teal-300" : "text-slate-400"}>{m.staff ? "Staff" : "Bot"}: {String(m.answer).replace(/^\[staff\]\s*/, "")}</div>}
                  </div>
                ))}
              </div>
              <div className="mt-3 flex gap-2">
                <input
                  className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                  placeholder={t.replyPlaceholder}
                  value={reply}
                  onChange={(e) => setReply(e.target.value)}
                  onKeyDown={(e) => { if (e.key === "Enter") sendReply(); }}
                />
                <button type="button" className="rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950" onClick={sendReply}>
                  {t.send}
                </button>
              </div>
            </>
          )}
        </div>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">{t.promotions}</h2>
        <ul className="mt-3 space-y-2 text-sm">
          {promos.map((promo) => (
            <li key={promo.id} className="flex flex-wrap items-center justify-between gap-2 rounded bg-slate-900 px-3 py-2">
              <div>
                <div className="font-medium">{promo.title} {!promo.active && <span className="text-xs text-slate-500">({t.inactive})</span>}</div>
                <div className="text-xs text-slate-400">{promo.details}</div>
                <div className="text-xs text-slate-500">{promo.startsOn || "—"} → {promo.endsOn || "—"}{promo.runningToday ? " · today" : ""}</div>
              </div>
              {promo.active && (
                <button type="button" className="rounded bg-slate-800 px-2 py-1 text-xs" onClick={() => deactivatePromo(promo.id)}>
                  {t.deactivate}
                </button>
              )}
            </li>
          ))}
        </ul>
        <div className="mt-3 grid gap-2 md:grid-cols-2 xl:grid-cols-4">
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" placeholder={t.promoTitle} value={promoForm.title} onChange={(e) => setPromoForm({ ...promoForm, title: e.target.value })} />
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" placeholder={t.promoDetails} value={promoForm.details} onChange={(e) => setPromoForm({ ...promoForm, details: e.target.value })} />
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" type="date" title={t.promoStarts} value={promoForm.startsOn} onChange={(e) => setPromoForm({ ...promoForm, startsOn: e.target.value })} />
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" type="date" title={t.promoEnds} value={promoForm.endsOn} onChange={(e) => setPromoForm({ ...promoForm, endsOn: e.target.value })} />
        </div>
        <button type="button" className="mt-3 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950" onClick={addPromo}>
          {t.addPromo}
        </button>
      </div>
    </section>
  );
}

function Marketplace({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");

  async function load() {
    setData(await api("/api/marketplace/" + company));
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, [company]);

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.market}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.marketIntro} {t.noPayment}</p>
      <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        {(data.listings || []).map((person: any) => (
          <article key={person.code} className="rounded-xl border border-slate-800 bg-slate-950 p-4">
            <div className="text-lg">{person.name}</div>
            <div className="text-sm text-slate-400">{person.role}</div>
            <div className="mt-2 text-sm">{t.rating} {person.rating} · RM {person.pricePerHourRm}{t.perHour}</div>
            <div className="mt-2 text-xs text-slate-500">{t.skills}</div>
            <div className="mt-1 flex flex-wrap gap-1">
              {(person.skills || []).map((skill: string) => (
                <span key={skill} className="rounded bg-slate-900 px-2 py-1 text-xs">{skill}</span>
              ))}
            </div>
            <div className="mt-2 text-xs text-slate-500">{(person.languages || []).join(" · ")} · {person.source}</div>
            {person.available ? (
              <button
                type="button"
                className="mt-3 w-full rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950"
                onClick={async () => {
                  setError("");
                  try {
                    await api("/api/marketplace/hire", {
                      method: "POST",
                      headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ tenantCode: company, listingCode: person.code })
                    });
                    setNote(person.name + " — " + t.hireSaved + " " + t.noPayment);
                    await load();
                  } catch (err) {
                    setError(err instanceof Error ? err.message : "Cannot save hire");
                  }
                }}
              >
                {t.hireNow}
              </button>
            ) : (
              <button type="button" className="mt-3 w-full rounded bg-slate-800 px-3 py-2 text-sm text-slate-400" disabled>
                {t.unavailable}
              </button>
            )}
          </article>
        ))}
      </div>
      {(data.listings || []).length === 0 && <p className="mt-4 text-sm text-slate-500">0</p>}
      {note && <p className="mt-3 text-sm text-slate-300">{note}</p>}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <h2 className="mt-6 text-lg">{t.requests}</h2>
      <ul className="mt-2 space-y-2 text-sm">
        {(data.requests || []).map((row: any) => (
          <li key={row.id} className="rounded bg-slate-900 p-3">
            {row.name} · {row.status} · {t.noPayment}
          </li>
        ))}
        {(data.requests || []).length === 0 && <li className="text-slate-500">0</li>}
      </ul>
    </section>
  );
}

function Card({ label, value }: { label: string; value: number | string }) {
  return (
    <div className="min-w-0 rounded-xl bg-slate-900 p-4">
      <div className="break-words text-xs uppercase text-slate-400">{label}</div>
      <div className="mt-1 text-2xl">{value}</div>
    </div>
  );
}
