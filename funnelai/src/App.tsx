import { ChangeEvent, FormEvent, useEffect, useRef, useState } from "react";
import { groupKnowledge, previewKnowledge, type KnowledgeRecord } from "./groupKnowledge";

const hoverEmerald = "transition-colors enabled:hover:bg-emerald-300";
const hoverTeal = "transition-colors enabled:hover:bg-teal-500";
const hoverTealChip = "transition-colors hover:bg-teal-800";
const hoverTealSoft = "transition-colors hover:bg-teal-900";
const hoverSlate = "transition-colors enabled:hover:bg-slate-700";
const hoverSlateMid = "transition-colors enabled:hover:bg-slate-600";
const hoverActive = "transition enabled:hover:brightness-110";

type Page =
  | "dashboard"
  | "engine"
  | "funnel"
  | "social"
  | "child"
  | "crm"
  | "intake"
  | "knowledge"
  | "promoSchedule"
  | "market"
  | "analytics"
  | "billing"
  | "users";

type Lang = "en" | "ms" | "zh";

const copy: Record<Lang, Record<string, string>> = {
  en: {
    login: "Sign in",
    email: "Username",
    password: "Password",
    enter: "Sign in",
    hint: "Use the email and password stored for your company. Alibaba Cloud hosts the server. Google sign-in is not used.",
    idleSignedOut: "You were signed out after a period of no use.",
    sample: "Sample: billing@demo-clinic.local / demo-clinic",
    dashboard: "Dashboard",
    engine: "AI Engine Hub",
    funnel: "Funnel Builder",
    social: "Social Publisher",
    child: "AI Chatbot & Voice",
    crm: "CRM & Integrations",
    intake: "WhatsApp questions",
    knowledge: "Knowledge",
    market: "Human Marketplace",
    analytics: "Analytics & Reports",
    billing: "Settings & Billing",
    users: "User config",
    later: "Later",
    leads: "Prospects",
    actions: "AI actions",
    revenue: "Revenue",
    activity: "Conversations",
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
    logout: "Sign out",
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
    strategies: "AI-Generated Strategies",
    generate: "Generate new strategy",
    prompt: "Staff prompt",
    notLoaded: "This template is not loaded yet.",
    fromKnowledge: "Loaded from this company's knowledge.",
    staffSaved: "Saved for this company and stage. No model was called and no price was added.",
    noEvents: "No events are stored for this stage.",
    noStrategies: "No strategies are stored for {stage}.",
    channels: "Active Channels",
    stageMetrics: "Stage Metrics",
    industryTemplates: "Industry Templates",
    stageTofu: "TOFU — Awareness",
    stageMofu: "MOFU — Consideration",
    stageBofu: "BOFU — Decision",
    stagePost: "Post-Sale — Retention",
    stageAdvocacy: "Advocacy — Referral",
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
    funnelSubtitle: "AI-powered full-funnel strategy engine. Industry-specific logic for every stage.",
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
    videoNote: "Gemini Omni 1.2 Flash, Runway, Kling, and Sora have no key. Status stays not connected. No video file is created.",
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
    tags: "Tags",
    intakeIntro: "When a customer shows interest or wants to book, the bot asks these questions on WhatsApp, in this order. Each reply is stored on that customer's record.",
    questionsTitle: "Questions",
    handoverTitle: "Handover rules",
    questionLabel: "Question asked on WhatsApp",
    required: "Mandatory",
    phrases: "Phrases, separated by commas",
    medical: "Medical",
    addRow: "Add",
    deleteSelected: "Delete selected",
    moveUp: "Up",
    moveDown: "Down",
    saved: "Saved",
    answers: "Answers stored",
    knowledgeIntro: "Add the latest facts for this company. Typed notes and the text inside a PDF, Word file, or photo are stored in the knowledge base. The original file is not kept.",
    knowledgeTitle: "Title",
    knowledgeText: "Type the latest information",
    knowledgeSave: "Save text",
    knowledgeFile: "PDF, Word, JPG, or PNG",
    knowledgeUpload: "Upload file",
    knowledgeSaving: "Saving",
    knowledgeDeleting: "Deleting",
    actionUpgrading: "Upgrading",
    actionWorking: "Working",
    actionSigningIn: "Signing in",
    knowledgeStored: "Stored knowledge",
    knowledgeEmpty: "No knowledge is stored yet.",
    knowledgeRemove: "Remove",
    knowledgeParts: "{n} parts",
    knowledgeShow: "Show all",
    knowledgeHide: "Show less",
    knowledgeSelectAll: "Select all",
    knowledgeCount: "{n} of {max} included",
    knowledgeCountPaid: "{n} stored · VIP",
    knowledgeSubscribe: "Subscribe knowledge base",
    knowledgeRegular: "Regular",
    knowledgeRegularDetail: "10 items",
    knowledgePremium: "Premium",
    knowledgePremiumDetail: "20 items · 10 USD / month",
    knowledgeVip: "VIP",
    knowledgeVipDetail: "Unlimited · 20 USD / month",
    knowledgeCurrent: "Current",
    tierTitle: "Account tier",
    tierYours: "Your tier",
    tierMember: "Member",
    tierType: "Member tier",
    tierBenefits: "Each tier includes a different knowledge allowance.",
    tierRegularBenefit: "Store 10 knowledge items. Included with the account.",
    tierPremiumBenefit: "Store 20 knowledge items. 10 USD every month.",
    tierVipBenefit: "Store unlimited knowledge items. 20 USD every month.",
    tierUpgrade: "Upgrade",
    tierMonthly: "Upgrades are billed every month through Stripe.",
    crmTagsTitle: "CRM tags",
    crmTagsIntro: "Tags for this company, in the order they are checked. A message gets a tag when it contains one of that tag's phrases. Explicit-only tags apply only when the customer says the phrase.",
    tagLabel: "Tag name",
    explicitOnly: "Explicit only",
    crmTagsEmpty: "No tags. New messages are not auto-tagged.",
    promoSchedule: "Promo schedule",
    promoScheduleIntro: "Send a verified promotion on the clinic WhatsApp number. Choose a monthly day, a custom period, one date, or an interest match.",
    promoSchedulePick: "Promotion",
    promoScheduleMode: "When to send",
    promoScheduleMonthly: "Every month",
    promoScheduleEvery: "Every N days",
    promoScheduleOnce: "Specific date",
    promoScheduleInterest: "Interest match",
    promoScheduleDay: "Day of month",
    promoScheduleInterval: "Days between sends",
    promoScheduleDate: "Send date",
    promoScheduleEnabled: "Enabled",
    promoScheduleSave: "Save schedule",
    promoScheduleSaved: "Saved schedules",
    promoScheduleEmpty: "No schedules yet.",
    promoScheduleDelete: "Delete",
    promoScheduleEdit: "Edit",
    promoScheduleCancel: "Cancel",
    promoScheduleHint: "The message is the promotion title and details, plus a line that the clinic can help them book. It does not confirm an appointment. Leads in a staff handover are skipped. The same lead is not sent the same promotion again in that period. A Meta token is required for a live WhatsApp send.",
    promoScheduleInterestHint: "Sends when the promotion title or details share a word with the lead interest or CRM tags.",
    promoScheduleNone: "No verified promotions yet. Add one in CRM first.",
    promoScheduleLast: "Last run",
    promoSent: "Promotion",
    bookings: "Booking",
    bookingEmpty: "No bookings yet.",
    bookingName: "Name",
    bookingContact: "Contact",
    bookingIc: "IC",
    bookingDate: "Preferred date",
    bookingConcern: "Main skin concern",
    bookingOccupation: "Occupation",
    bookingBudget: "Budget",
    bookingFound: "How they found Nuvo Clinic",
    bookingVisit: "First visit or existing customer",
    bookingPrevious: "Previous aesthetic treatments",
    activityName: "Name",
    activityContact: "Contact",
    activityAnswer: "Answer",
    activityQuestion: "Question",
    activityTime: "Time",
    activityPrev: "Previous",
    activityNext: "Next",
    recentSessions: "Recent sessions",
    capturedData: "Captured data",
    cacheHit: "Cache hit",
    noConversations: "No conversations yet.",
    handedToHuman: "handed to human",
    conversationReply: "Reply to the customer",
    conversationSend: "Send",
    conversationHandOver: "Hand to a person",
    conversationHandBack: "Hand back to the bot",
    conversationReplying: "Sending",
    conversationInterest: "Treatment interest",
    conversationTime: "Preferred time",
    totalLeads: "Total leads",
    conversion: "Conversion",
    conversionBasis: "Converted / leads",
    aiToday: "AI actions today",
    funnelPerformance: "Full funnel performance",
    funnelEmpty: "No one is in this step yet.",
    funnelWhen: "When",
    funnelNote: "Note",
    funnelAware: "Saw our offer",
    funnelEngage: "Started WhatsApp chat",
    funnelInterest: "Asked about a treatment",
    funnelBooking: "Requested a booking",
    funnelConverted: "Became a customer",
    platformOverview: "Platform performance overview",
    metricMessages: "Messages",
    revenueNote: "No revenue is stored.",
    analyticsSubtitle: "AI-generated weekly monthly performance reports. All platforms unified.",
    analyticsImpressions: "Total impressions",
    analyticsClicks: "Total clicks",
    analyticsConversions: "Lead conversions",
    analyticsRevenue: "Revenue generated",
    analyticsSavings: "AI cost savings",
    analyticsAdNote: "Impressions and clicks stay 0 until an ad account is connected.",
    analyticsTrend: "Monthly revenue trend",
    analyticsWeekly: "Weekly",
    analyticsMonthly: "Monthly",
    analyticsQuarterly: "Quarterly",
    analyticsNoRevenue: "No revenue is stored for this period.",
    analyticsReports: "AI-Generated Reports",
    analyticsNoReports: "No reports are stored yet.",
    analyticsReport: "Report",
    analyticsDownload: "Download",
    analyticsSeo: "Google SEO Performance",
    analyticsSeoOff: "Google Search Console is not connected.",
    analyticsSeoKeywords: "Keywords tracked",
    usersTitle: "User configuration",
    usersCompany: "Company",
    usersRole: "Role",
    usersPermission: "Permission",
    usersCreate: "Create user",
    usersCode: "Code",
    usersName: "Name",
    usersLogin: "Login",
    usersPassword: "Password",
    usersSave: "Save",
    usersSaved: "Saved.",
    usersLocked: "Owner and admin keep every page.",
    usersEmpty: "Nothing here yet.",
    signedIn: "Signed in",
    usersColony: "Colony",
    colonySprout: "Sprout",
    colonySproutFor: "For solo founders and single outlets",
    colonySprout1: "1 AI chatbot",
    colonySprout2: "2 connected channels",
    colonySprout3: "Monthly content calendar",
    colonySprout4: "Lead inbox and basic CRM",
    colonyGrove: "Grove",
    colonyGroveFor: "For growing brands with a small team",
    colonyGroveTag: "Most chosen",
    colonyGrove1: "3 AI chatbots with distinct personalities",
    colonyGrove2: "All supported channels",
    colonyGrove3: "Funnel builder and follow-up automation",
    colonyGrove4: "Weekly performance reports",
    colonyCanopy: "Canopy",
    colonyCanopyFor: "For agencies and multi-outlet groups",
    colonyCanopy1: "Unlimited chatbots and workspaces",
    colonyCanopy2: "Voice bot and human expert marketplace",
    colonyCanopy3: "White-label client reporting",
    colonyCanopy4: "Priority onboarding",
    soon: "Soon",
    usersFilter: "Filter",
    usersEdit: "Edit",
    usersDelete: "Delete",
    usersCancel: "Cancel",
    usersActions: "Actions",
    roleOwner: "Owner",
    roleStaff: "Staff",
    roleAdmin: "Admin",
    usersKeepOwner: "A company must keep at least one owner."
  },
  ms: {
    login: "Log masuk",
    email: "Nama pengguna",
    password: "Kata laluan",
    enter: "Log masuk",
    hint: "Guna e-mel dan kata laluan syarikat anda. Alibaba Cloud hanya hos pelayan. Log masuk Google tidak digunakan.",
    idleSignedOut: "Anda telah log keluar kerana tiada aktiviti.",
    sample: "Contoh: billing@demo-clinic.local / demo-clinic",
    dashboard: "Papan pemuka",
    engine: "Enjin AI",
    funnel: "Pembina corong",
    social: "Penerbit sosial",
    child: "Chatbot AI & suara",
    crm: "CRM & integrasi",
    intake: "Soalan WhatsApp",
    knowledge: "Pengetahuan",
    market: "Pasaran manusia",
    analytics: "Analitik & laporan",
    billing: "Tetapan & bil",
    users: "Konfig pengguna",
    later: "Kemudian",
    leads: "Prospek",
    actions: "Tindakan AI",
    revenue: "Hasil",
    activity: "Perbualan",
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
    strategies: "Strategi dijana AI",
    generate: "Jana strategi baharu",
    prompt: "Arahan kakitangan",
    notLoaded: "Templat ini belum dimuatkan.",
    fromKnowledge: "Dimuat dari pengetahuan syarikat ini.",
    staffSaved: "Disimpan untuk syarikat dan peringkat ini. Tiada model dipanggil dan tiada harga ditambah.",
    noEvents: "Tiada peristiwa disimpan untuk peringkat ini.",
    noStrategies: "Tiada strategi disimpan untuk {stage}.",
    channels: "Saluran aktif",
    stageMetrics: "Metrik peringkat",
    industryTemplates: "Templat industri",
    stageTofu: "TOFU — Kesedaran",
    stageMofu: "MOFU — Pertimbangan",
    stageBofu: "BOFU — Keputusan",
    stagePost: "Selepas jualan — Pengekalan",
    stageAdvocacy: "Advokasi — Rujukan",
    groupCrm: "CRM",
    groupChat: "Sembang",
    groupAds: "Iklan",
    groupCommerce: "Dagangan",
    connect: "Sambung",
    connected: "Disambung",
    crmNote: "Sistem ini tidak disambung.",
    funnelSubtitle: "Enjin strategi corong penuh berkuasa AI. Logik khusus industri untuk setiap peringkat.",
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
    videoNote: "Gemini Omni 1.2 Flash, Runway, Kling, dan Sora tiada kunci. Status kekal tidak disambung. Tiada fail video dicipta.",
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
    tags: "Tag",
    intakeIntro: "Bila pelanggan berminat atau mahu tempah, bot tanya soalan ini di WhatsApp mengikut turutan ini. Setiap jawapan disimpan pada rekod pelanggan itu.",
    questionsTitle: "Soalan",
    handoverTitle: "Peraturan serahan",
    questionLabel: "Soalan yang ditanya di WhatsApp",
    required: "Wajib",
    phrases: "Frasa, dipisah dengan koma",
    medical: "Perubatan",
    addRow: "Tambah",
    deleteSelected: "Padam yang dipilih",
    moveUp: "Naik",
    moveDown: "Turun",
    saved: "Disimpan",
    answers: "Jawapan disimpan",
    knowledgeIntro: "Tambah fakta terkini untuk syarikat ini. Nota yang ditaip dan teks dalam PDF, fail Word, atau foto disimpan dalam pangkalan pengetahuan. Fail asal tidak disimpan.",
    knowledgeTitle: "Tajuk",
    knowledgeText: "Taip maklumat terkini",
    knowledgeSave: "Simpan teks",
    knowledgeFile: "PDF, Word, JPG, atau PNG",
    knowledgeUpload: "Muat naik fail",
    knowledgeSaving: "Menyimpan",
    knowledgeDeleting: "Memadam",
    actionUpgrading: "Menaik taraf",
    actionWorking: "Sedang dijalankan",
    actionSigningIn: "Log masuk",
    knowledgeStored: "Pengetahuan disimpan",
    knowledgeEmpty: "Tiada pengetahuan disimpan lagi.",
    knowledgeRemove: "Buang",
    knowledgeParts: "{n} bahagian",
    knowledgeShow: "Tunjuk semua",
    knowledgeHide: "Tunjuk kurang",
    knowledgeSelectAll: "Pilih semua",
    knowledgeCount: "{n} daripada {max} disertakan",
    knowledgeCountPaid: "{n} disimpan · VIP",
    knowledgeSubscribe: "Langgan pangkalan pengetahuan",
    knowledgeRegular: "Biasa",
    knowledgeRegularDetail: "10 item",
    knowledgePremium: "Premium",
    knowledgePremiumDetail: "20 item · 10 USD / bulan",
    knowledgeVip: "VIP",
    knowledgeVipDetail: "Tanpa had · 20 USD / bulan",
    knowledgeCurrent: "Semasa",
    tierTitle: "Peringkat akaun",
    tierYours: "Peringkat anda",
    tierMember: "Ahli",
    tierType: "Peringkat ahli",
    tierBenefits: "Setiap peringkat mempunyai elaun pengetahuan yang berbeza.",
    tierRegularBenefit: "Simpan 10 item pengetahuan. Disertakan dengan akaun.",
    tierPremiumBenefit: "Simpan 20 item pengetahuan. 10 USD setiap bulan.",
    tierVipBenefit: "Simpan item pengetahuan tanpa had. 20 USD setiap bulan.",
    tierUpgrade: "Naik taraf",
    tierMonthly: "Naik taraf dibil setiap bulan melalui Stripe.",
    crmTagsTitle: "Tag CRM",
    crmTagsIntro: "Tag untuk syarikat ini, mengikut turutan semakan. Mesej mendapat tag bila ia mengandungi salah satu frasa tag itu. Tag eksplisit hanya dipakai bila pelanggan menyebut frasa itu.",
    tagLabel: "Nama tag",
    explicitOnly: "Eksplisit sahaja",
    crmTagsEmpty: "Tiada tag. Mesej baharu tidak ditag secara automatik.",
    promoSchedule: "Jadual promosi",
    promoScheduleIntro: "Hantar promosi yang disahkan pada nombor WhatsApp klinik. Pilih hari setiap bulan, tempoh tersuai, satu tarikh, atau padanan minat.",
    promoSchedulePick: "Promosi",
    promoScheduleMode: "Bila hendak hantar",
    promoScheduleMonthly: "Setiap bulan",
    promoScheduleEvery: "Setiap N hari",
    promoScheduleOnce: "Tarikh tertentu",
    promoScheduleInterest: "Padanan minat",
    promoScheduleDay: "Hari dalam bulan",
    promoScheduleInterval: "Hari antara hantaran",
    promoScheduleDate: "Tarikh hantar",
    promoScheduleEnabled: "Diaktifkan",
    promoScheduleSave: "Simpan jadual",
    promoScheduleSaved: "Jadual disimpan",
    promoScheduleEmpty: "Tiada jadual lagi.",
    promoScheduleDelete: "Padam",
    promoScheduleEdit: "Sunting",
    promoScheduleCancel: "Batal",
    promoScheduleHint: "Mesej ialah tajuk dan butiran promosi, serta ayat bahawa klinik boleh bantu tempah. Ia tidak mengesahkan temu janji. Prospek yang sedang diserahkan kepada staf dilangkau. Prospek yang sama tidak menerima promosi yang sama lagi dalam tempoh itu. Token Meta diperlukan untuk hantaran WhatsApp sebenar.",
    promoScheduleInterestHint: "Dihantar bila tajuk atau butiran promosi berkongsi perkataan dengan minat prospek atau tag CRM.",
    promoScheduleNone: "Tiada promosi disahkan lagi. Tambah satu di CRM dahulu.",
    promoScheduleLast: "Larian terakhir",
    promoSent: "Promosi",
    bookings: "Tempahan",
    bookingEmpty: "Tiada tempahan lagi.",
    bookingName: "Nama",
    bookingContact: "Kenalan",
    bookingIc: "IC",
    bookingDate: "Tarikh pilihan",
    bookingConcern: "Masalah kulit utama",
    bookingOccupation: "Pekerjaan",
    bookingBudget: "Bajet",
    bookingFound: "Bagaimana mereka temui Nuvo Clinic",
    bookingVisit: "Lawatan pertama atau pelanggan sedia ada",
    bookingPrevious: "Rawatan estetik sebelum ini",
    activityName: "Nama",
    activityContact: "Kenalan",
    activityAnswer: "Jawapan",
    activityQuestion: "Soalan",
    activityTime: "Masa",
    activityPrev: "Sebelum",
    activityNext: "Seterusnya",
    recentSessions: "Sesi terkini",
    capturedData: "Data ditangkap",
    cacheHit: "Padanan cache",
    noConversations: "Belum ada perbualan.",
    handedToHuman: "diserahkan kepada manusia",
    conversationReply: "Balas pelanggan",
    conversationSend: "Hantar",
    conversationHandOver: "Serah kepada manusia",
    conversationHandBack: "Serah balik kepada bot",
    conversationReplying: "Menghantar",
    conversationInterest: "Minat rawatan",
    conversationTime: "Masa pilihan",
    totalLeads: "Jumlah prospek",
    conversion: "Penukaran",
    conversionBasis: "Yang bertukar / prospek",
    aiToday: "Tindakan AI hari ini",
    funnelPerformance: "Prestasi corong penuh",
    funnelEmpty: "Tiada sesiapa dalam langkah ini.",
    funnelWhen: "Masa",
    funnelNote: "Nota",
    funnelAware: "Tengok tawaran kami",
    funnelEngage: "Mula chat WhatsApp",
    funnelInterest: "Tanya tentang rawatan",
    funnelBooking: "Minta tempahan",
    funnelConverted: "Jadi pelanggan",
    platformOverview: "Gambaran prestasi platform",
    metricMessages: "Mesej",
    revenueNote: "Tiada hasil disimpan.",
    analyticsSubtitle: "Laporan prestasi mingguan dan bulanan dijana AI. Semua platform disatukan.",
    analyticsImpressions: "Jumlah teraan",
    analyticsClicks: "Jumlah klik",
    analyticsConversions: "Penukaran prospek",
    analyticsRevenue: "Hasil dijana",
    analyticsSavings: "Penjimatan kos AI",
    analyticsAdNote: "Teraan dan klik kekal 0 sehingga akaun iklan disambung.",
    analyticsTrend: "Trend hasil bulanan",
    analyticsWeekly: "Mingguan",
    analyticsMonthly: "Bulanan",
    analyticsQuarterly: "Suku tahun",
    analyticsNoRevenue: "Tiada hasil disimpan untuk tempoh ini.",
    analyticsReports: "Laporan dijana AI",
    analyticsNoReports: "Tiada laporan disimpan lagi.",
    analyticsReport: "Laporan",
    analyticsDownload: "Muat turun",
    analyticsSeo: "Prestasi SEO Google",
    analyticsSeoOff: "Google Search Console tidak disambung.",
    analyticsSeoKeywords: "Kata kunci dijejak",
    usersTitle: "Konfigurasi pengguna",
    usersCompany: "Syarikat",
    usersRole: "Peranan",
    usersPermission: "Kebenaran",
    usersCreate: "Cipta pengguna",
    usersCode: "Kod",
    usersName: "Nama",
    usersLogin: "Log masuk",
    usersPassword: "Kata laluan",
    usersSave: "Simpan",
    usersSaved: "Disimpan.",
    usersLocked: "Pemilik dan admin kekal dengan setiap halaman.",
    usersEmpty: "Tiada apa-apa lagi.",
    signedIn: "Sudah log masuk",
    usersColony: "Koloni",
    colonySprout: "Sprout",
    colonySproutFor: "Untuk pengasas solo dan satu cawangan",
    colonySprout1: "1 chatbot AI",
    colonySprout2: "2 saluran yang disambung",
    colonySprout3: "Kalendar kandungan bulanan",
    colonySprout4: "Peti masuk petunjuk dan CRM asas",
    colonyGrove: "Grove",
    colonyGroveFor: "Untuk jenama yang berkembang dengan pasukan kecil",
    colonyGroveTag: "Paling dipilih",
    colonyGrove1: "3 chatbot AI dengan personaliti berbeza",
    colonyGrove2: "Semua saluran yang disokong",
    colonyGrove3: "Pembina corong dan automasi susulan",
    colonyGrove4: "Laporan prestasi mingguan",
    colonyCanopy: "Canopy",
    colonyCanopyFor: "Untuk agensi dan kumpulan berbilang cawangan",
    colonyCanopy1: "Chatbot dan ruang kerja tanpa had",
    colonyCanopy2: "Bot suara dan pasar pakar manusia",
    colonyCanopy3: "Laporan pelanggan white-label",
    colonyCanopy4: "Onboarding keutamaan",
    soon: "Soon",
    usersFilter: "Tapis",
    usersEdit: "Sunting",
    usersDelete: "Padam",
    usersCancel: "Batal",
    usersActions: "Tindakan",
    roleOwner: "Pemilik",
    roleStaff: "Kakitangan",
    roleAdmin: "Admin",
    usersKeepOwner: "Syarikat mesti menyimpan sekurang-kurangnya seorang pemilik."
  },
  zh: {
    login: "登录",
    email: "用户名",
    password: "密码",
    enter: "登录",
    hint: "请使用为贵公司保存的邮箱和密码。服务器由阿里云托管。不使用 Google 登录。",
    idleSignedOut: "由于一段时间未使用，您已退出登录。",
    sample: "示例：billing@demo-clinic.local / demo-clinic",
    dashboard: "仪表板",
    engine: "AI 引擎中心",
    funnel: "漏斗搭建",
    social: "社交发布",
    child: "AI 聊天机器人与语音",
    crm: "CRM 与集成",
    intake: "WhatsApp 问题",
    knowledge: "知识库",
    market: "人才市场",
    analytics: "分析与报表",
    billing: "设置与账单",
    users: "用户配置",
    later: "稍后",
    leads: "潜在客户",
    actions: "AI 操作",
    revenue: "收入",
    activity: "对话",
    schedule: "排期发布",
    caption: "文案",
    campaign: "活动",
    ask: "询问 AI 助手",
    question: "问题",
    send: "发送",
    save: "保存",
    persona: "人设",
    upload: "上传 .txt 知识文件",
    checkout: "开始结账",
    logout: "离开",
    collapse: "收起",
    expand: "菜单",
    when: "排期时间",
    media: "媒体链接",
    igMedia: "Instagram 需要媒体链接。",
    posts: "帖子",
    autoPost: "自动发布",
    autoPostOff: "自动发布尚未上线。",
    autoReply: "AI 自动回复",
    autoReplyOff: "自动回复未连接。",
    oneReply: "通过 AI 助手回复一次",
    notConnected: "未连接",
    r1schedule: "R1 排期",
    inactive: "未启用",
    active: "已启用",
    reach: "触达",
    ctr: "点击率",
    cost: "费用",
    noAd: "在广告账户存在之前，触达、点击率和费用保持为 0。",
    strategies: "AI 生成的策略",
    generate: "生成新策略",
    prompt: "员工提示",
    notLoaded: "此模板尚未加载。",
    fromKnowledge: "从本公司的知识库加载。",
    staffSaved: "已为本公司和此阶段保存。未调用模型，也未添加价格。",
    noEvents: "此阶段没有已保存的事件。",
    noStrategies: "{stage} 没有已保存的策略。",
    channels: "活跃渠道",
    stageMetrics: "阶段指标",
    industryTemplates: "行业模板",
    stageTofu: "TOFU — 认知",
    stageMofu: "MOFU — 考虑",
    stageBofu: "BOFU — 决策",
    stagePost: "售后 — 留存",
    stageAdvocacy: "倡导 — 推荐",
    groupCrm: "CRM",
    groupChat: "聊天",
    groupAds: "广告",
    groupCommerce: "电商",
    connect: "连接",
    connected: "已连接",
    crmNote: "此系统未连接。",
    crmLeads: "WhatsApp 潜在客户",
    crmChat: "同一号码聊天",
    crmReply: "员工回复",
    crmResume: "恢复机器人",
    crmHandover: "转人工",
    crmPromos: "已核实促销",
    crmAddPromo: "添加促销",
    crmTitle: "标题",
    crmDetails: "详情",
    crmStarts: "开始",
    crmEnds: "结束",
    crmNoLead: "选择一位潜在客户以打开诊所 WhatsApp 对话。",
    crmBotPaused: "机器人已暂停——员工通过诊所号码继续此对话。",
    funnelSubtitle: "AI 驱动的全漏斗策略引擎。每个阶段都有行业专属逻辑。",
    funnelIntro: "美容与健康是已加载的演示。其他模板会保存所选内容，不会添加策略或价格。",
    socialIntro: "Facebook 和 Instagram 可以排期。TikTok、XHS、LinkedIn、YouTube Shorts、Google Business 和 Telegram 仅保存，不会发送。",
    notSent: "未发送",
    notSentDetail: "未发送。未保存服务商密钥，因此未调用该网络。",
    marketIntro: "来自客户样稿的示例人员。来源：sample。立即聘用会为本公司保存一条请求。",
    noPayment: "未收取任何费用。",
    hireNow: "立即聘用",
    unavailable: "目前不可用",
    hireSaved: "聘用请求已保存。",
    requests: "聘用请求",
    rating: "评分",
    skills: "技能",
    perHour: "/小时",
    spoken: "语音跟进",
    voiceCold: "冷线索再激活",
    voicePost: "护理后跟进",
    voiceWin: "流失老客户挽回",
    placeCall: "拨打电话",
    noVoiceKey: "未保存语音服务商密钥。通话不会发出。",
    videoTitle: "视频标题",
    videoPrompt: "视频提示",
    createVideo: "保存视频任务",
    videoJobs: "视频任务",
    videoNote: "Gemini Omni 1.2 Flash、Runway、Kling 和 Sora 没有密钥。状态保持未连接。不会生成视频文件。",
    crmInbox: "WhatsApp 收件箱",
    crmInboxIntro: "客户向诊所号码发消息。员工在此通过同一个 Meta 号码回复。转人工时机器人会暂停。",
    selectLead: "选择潜在客户",
    replyPlaceholder: "以诊所身份回复（同一 WhatsApp 号码）",
    resumeBot: "恢复机器人",
    handoverBadge: "转人工",
    promotions: "已核实促销",
    promoTitle: "标题",
    promoDetails: "详情",
    promoStarts: "开始",
    promoEnds: "结束",
    addPromo: "添加促销",
    deactivate: "停用",
    noLeads: "还没有潜在客户。",
    leadType: "类型",
    tags: "标签",
    intakeIntro: "当客户表现出兴趣或想预约时，机器人会按此顺序在 WhatsApp 上询问这些问题。每条回复都保存在该客户的记录上。",
    questionsTitle: "问题",
    handoverTitle: "转人工规则",
    questionLabel: "在 WhatsApp 上提出的问题",
    required: "必填",
    phrases: "短语，用逗号分隔",
    medical: "医疗",
    addRow: "添加",
    deleteSelected: "删除所选",
    moveUp: "上移",
    moveDown: "下移",
    saved: "已保存",
    answers: "已保存的回答",
    knowledgeIntro: "为本公司添加最新事实。输入的笔记，以及 PDF、Word 文件或照片中的文字，会存入知识库。原始文件不会保留。",
    knowledgeTitle: "标题",
    knowledgeText: "输入最新信息",
    knowledgeSave: "保存文字",
    knowledgeFile: "PDF、Word、JPG 或 PNG",
    knowledgeUpload: "上传文件",
    knowledgeSaving: "正在保存",
    knowledgeDeleting: "正在删除",
    actionUpgrading: "正在升级",
    actionWorking: "正在处理",
    actionSigningIn: "正在登录",
    knowledgeStored: "已存储的知识",
    knowledgeEmpty: "尚未存储知识。",
    knowledgeRemove: "移除",
    knowledgeParts: "{n} 部分",
    knowledgeShow: "显示全部",
    knowledgeHide: "收起",
    knowledgeSelectAll: "全选",
    knowledgeCount: "已包含 {n} / {max}",
    knowledgeCountPaid: "已存储 {n} 条 · VIP",
    knowledgeSubscribe: "订阅知识库",
    knowledgeRegular: "普通",
    knowledgeRegularDetail: "10 条",
    knowledgePremium: "高级",
    knowledgePremiumDetail: "20 条 · 每月 10 美元",
    knowledgeVip: "VIP",
    knowledgeVipDetail: "不限 · 每月 20 美元",
    knowledgeCurrent: "当前",
    tierTitle: "账户等级",
    tierYours: "您的等级",
    tierMember: "会员",
    tierType: "会员等级",
    tierBenefits: "每个等级包含不同的知识库额度。",
    tierRegularBenefit: "可存储 10 条知识。账户已包含。",
    tierPremiumBenefit: "可存储 20 条知识。每月 10 美元。",
    tierVipBenefit: "知识存储不限数量。每月 20 美元。",
    tierUpgrade: "升级",
    tierMonthly: "升级按月通过 Stripe 收费。",
    crmTagsTitle: "CRM 标签",
    crmTagsIntro: "本公司的标签，按检查顺序排列。消息包含某个标签的短语时会打上该标签。仅限明确提及的标签，只有客户说出该短语时才会使用。",
    tagLabel: "标签名称",
    explicitOnly: "仅限明确提及",
    crmTagsEmpty: "没有标签。新消息不会自动打标签。",
    promoSchedule: "促销排期",
    promoScheduleIntro: "通过诊所 WhatsApp 号码发送已核实的促销。可选每月某一天、自定义间隔、指定日期，或按兴趣匹配。",
    promoSchedulePick: "促销",
    promoScheduleMode: "发送时间",
    promoScheduleMonthly: "每月",
    promoScheduleEvery: "每 N 天",
    promoScheduleOnce: "指定日期",
    promoScheduleInterest: "兴趣匹配",
    promoScheduleDay: "每月第几天",
    promoScheduleInterval: "两次发送间隔天数",
    promoScheduleDate: "发送日期",
    promoScheduleEnabled: "启用",
    promoScheduleSave: "保存排期",
    promoScheduleSaved: "已保存的排期",
    promoScheduleEmpty: "还没有排期。",
    promoScheduleDelete: "删除",
    promoScheduleEdit: "编辑",
    promoScheduleCancel: "取消",
    promoScheduleHint: "消息只包含促销标题和详情，以及诊所可以协助预约的一句说明。不会确认预约。正在由员工接手的客户会被跳过。同一客户在同一周期内不会再次收到同一促销。真实 WhatsApp 发送需要 Meta 令牌。",
    promoScheduleInterestHint: "当促销标题或详情与客户兴趣或 CRM 标签有相同词语时发送。",
    promoScheduleNone: "还没有已核实的促销。请先在 CRM 中添加。",
    promoScheduleLast: "上次运行",
    promoSent: "促销",
    bookings: "预约",
    bookingEmpty: "还没有预约。",
    bookingName: "姓名",
    bookingContact: "联系方式",
    bookingIc: "身份证",
    bookingDate: "首选日期",
    bookingConcern: "主要皮肤问题",
    bookingOccupation: "职业",
    bookingBudget: "预算",
    bookingFound: "如何知道 Nuvo Clinic",
    bookingVisit: "首次到访或现有客户",
    bookingPrevious: "以往医美疗程",
    activityName: "姓名",
    activityContact: "联系方式",
    activityAnswer: "回答",
    activityQuestion: "问题",
    activityTime: "时间",
    activityPrev: "上一页",
    activityNext: "下一页",
    recentSessions: "最近会话",
    capturedData: "已采集资料",
    cacheHit: "缓存命中",
    noConversations: "还没有对话。",
    handedToHuman: "已转人工",
    conversationReply: "回复客户",
    conversationSend: "发送",
    conversationHandOver: "转给人工",
    conversationHandBack: "交回机器人",
    conversationReplying: "正在发送",
    conversationInterest: "感兴趣的疗程",
    conversationTime: "首选时间",
    totalLeads: "潜在客户总数",
    conversion: "转化",
    conversionBasis: "已转化 / 潜在客户",
    aiToday: "今日 AI 操作",
    funnelPerformance: "完整漏斗表现",
    funnelEmpty: "这一步还没有人。",
    funnelWhen: "时间",
    funnelNote: "备注",
    funnelAware: "看到了我们的优惠",
    funnelEngage: "开始了 WhatsApp 对话",
    funnelInterest: "询问了某项护理",
    funnelBooking: "提出了预约",
    funnelConverted: "成为了客户",
    platformOverview: "平台表现概览",
    metricMessages: "消息",
    revenueNote: "没有已存储的收入。",
    analyticsSubtitle: "AI 生成的每周与每月业绩报告。所有平台统一汇总。",
    analyticsImpressions: "总曝光",
    analyticsClicks: "总点击",
    analyticsConversions: "线索转化",
    analyticsRevenue: "产生的收入",
    analyticsSavings: "AI 成本节省",
    analyticsAdNote: "在广告账户连接之前，曝光和点击保持为 0。",
    analyticsTrend: "月收入趋势",
    analyticsWeekly: "每周",
    analyticsMonthly: "每月",
    analyticsQuarterly: "每季",
    analyticsNoRevenue: "此期间没有已存储的收入。",
    analyticsReports: "AI 生成的报告",
    analyticsNoReports: "还没有已存储的报告。",
    analyticsReport: "报告",
    analyticsDownload: "下载",
    analyticsSeo: "Google SEO 表现",
    analyticsSeoOff: "尚未连接 Google Search Console。",
    analyticsSeoKeywords: "已跟踪的关键词",
    usersTitle: "用户配置",
    usersCompany: "公司",
    usersRole: "角色",
    usersPermission: "权限",
    usersCreate: "创建用户",
    usersCode: "代码",
    usersName: "姓名",
    usersLogin: "登录名",
    usersPassword: "密码",
    usersSave: "保存",
    usersSaved: "已保存。",
    usersLocked: "拥有者和管理员保留全部页面。",
    usersEmpty: "这里还没有内容。",
    signedIn: "已登录",
    usersColony: "群落",
    colonySprout: "Sprout",
    colonySproutFor: "适合独立创始人和单店",
    colonySprout1: "1 个 AI 聊天机器人",
    colonySprout2: "2 个已连接渠道",
    colonySprout3: "每月内容日历",
    colonySprout4: "线索收件箱和基础 CRM",
    colonyGrove: "Grove",
    colonyGroveFor: "适合成长中的小团队品牌",
    colonyGroveTag: "最多人选择",
    colonyGrove1: "3 个个性不同的 AI 聊天机器人",
    colonyGrove2: "所有支持的渠道",
    colonyGrove3: "漏斗搭建和跟进自动化",
    colonyGrove4: "每周表现报告",
    colonyCanopy: "Canopy",
    colonyCanopyFor: "适合代理商和多门店集团",
    colonyCanopy1: "不限聊天机器人和工作区",
    colonyCanopy2: "语音机器人和人类专家市场",
    colonyCanopy3: "白标客户报告",
    colonyCanopy4: "优先上手引导",
    soon: "Soon",
    usersFilter: "筛选",
    usersEdit: "编辑",
    usersDelete: "删除",
    usersCancel: "取消",
    usersActions: "操作",
    roleOwner: "拥有者",
    roleStaff: "员工",
    roleAdmin: "管理员",
    usersKeepOwner: "公司必须保留至少一位拥有者。"
  }
};

const nav: { id: Page; key: string; r1: boolean; soon?: boolean }[] = [
  { id: "dashboard", key: "dashboard", r1: true },
  { id: "engine", key: "engine", r1: true },
  { id: "funnel", key: "funnel", r1: true },
  { id: "social", key: "social", r1: true, soon: true },
  { id: "child", key: "child", r1: true },
  { id: "crm", key: "crm", r1: true },
  { id: "intake", key: "intake", r1: true },
  { id: "knowledge", key: "knowledge", r1: true },
  { id: "promoSchedule", key: "promoSchedule", r1: true },
  { id: "market", key: "market", r1: true, soon: true },
  { id: "analytics", key: "analytics", r1: true },
  { id: "billing", key: "billing", r1: true, soon: true },
  { id: "users", key: "users", r1: true }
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
    case "intake":
      return (
        <svg {...common}>
          <path d="M8 6h12M8 12h12M8 18h12" />
          <path d="M4 6h.01M4 12h.01M4 18h.01" />
        </svg>
      );
    case "knowledge":
      return (
        <svg {...common}>
          <path d="M6 4h9l3 3v13H6z" />
          <path d="M14 4v4h4M8 12h8M8 16h6" />
        </svg>
      );
    case "promoSchedule":
      return (
        <svg {...common}>
          <rect x="4" y="5" width="16" height="15" rx="2" />
          <path d="M8 3v4M16 3v4M4 10h16" />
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
    case "users":
      return (
        <svg {...common}>
          <circle cx="9" cy="8" r="3" />
          <path d="M3.5 19c.8-3 2.8-4.5 5.5-4.5S14.2 16 15 19" />
          <path d="M17 8h4M19 6v4" />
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

function tierRank(code: string) {
  if (code === "VIP") return 2;
  if (code === "PREMIUM") return 1;
  return 0;
}

type Colony = "sprout" | "grove" | "canopy";

function colonyCode(value: unknown, companyCode?: string | null): Colony {
  const raw = typeof value === "string" ? value.trim().toLowerCase() : "";
  if (raw === "sprout" || raw === "grove" || raw === "canopy") return raw;
  if ((companyCode || "").trim().toLowerCase() === "antcore") return "grove";
  return "sprout";
}

function colonyTitleKey(code: Colony) {
  if (code === "grove") return "colonyGrove";
  if (code === "canopy") return "colonyCanopy";
  return "colonySprout";
}

function colonyPlan(t: Record<string, string>, value: string) {
  const code = colonyCode(value);
  const key = colonyTitleKey(code);
  return {
    code,
    title: t[key],
    audience: t[key + "For"],
    tag: code === "grove" ? t.colonyGroveTag : "",
    points: [1, 2, 3, 4].map((n) => t[key + n])
  };
}

async function api(path: string, options?: RequestInit) {
  const headers = new Headers(options && options.headers);
  const token = sessionStorage.getItem("token");
  if (token && !headers.has("Authorization")) {
    headers.set("Authorization", "Bearer " + token);
  }
  const response = await fetch(path, { ...options, headers });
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
    if (response.status === 401 && path.indexOf("/api/auth/login") !== 0) {
      window.dispatchEvent(new Event("funnelai-session-end"));
    }
    throw new Error(body.message || body.error || response.statusText || "Request failed");
  }
  return body;
}

function letterIcon(name: string) {
  const letter = (name || "F").trim().charAt(0).toUpperCase() || "F";
  const canvas = document.createElement("canvas");
  canvas.width = 64;
  canvas.height = 64;
  const ctx = canvas.getContext("2d");
  if (!ctx) return "";
  ctx.fillStyle = "#2dd4bf";
  ctx.beginPath();
  ctx.arc(32, 32, 32, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = "#020617";
  ctx.font = "bold 36px sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(letter, 32, 34);
  return canvas.toDataURL("image/png");
}

function applyCompanyTab(name: string, mark: string) {
  const href = mark || letterIcon(name || "F");
  let link = document.querySelector<HTMLLinkElement>("link[rel='icon']");
  if (!link) {
    link = document.createElement("link");
    link.rel = "icon";
    document.head.appendChild(link);
  }
  link.href = href;
  document.title = name ? name : "FunnelAI";
}

function storedPages(): Page[] {
  try {
    const raw = sessionStorage.getItem("pages");
    const parsed = raw ? JSON.parse(raw) : null;
    if (Array.isArray(parsed) && parsed.length > 0) {
      return nav.map((item) => item.id).filter((id) => parsed.indexOf(id) >= 0);
    }
  } catch {
    /* a bad saved list still shows every page */
  }
  return nav.map((item) => item.id);
}

function useActionLock() {
  const [busy, setBusy] = useState("");
  const lock = useRef("");
  function start(key: string) {
    if (lock.current) return false;
    lock.current = key;
    setBusy(key);
    return true;
  }
  function finish() {
    lock.current = "";
    setBusy("");
  }
  function held() {
    return lock.current !== "";
  }
  return { busy, start, finish, held };
}

function fieldKey(parts: Array<string | number | boolean | null | undefined>) {
  return parts.map((part) => (part == null ? "" : String(part))).join("\n");
}

function personaKey(row: any) {
  return fieldKey([
    row?.persona || "",
    !!row?.qualify,
    !!row?.book,
    !!row?.followUp,
    !!row?.handoff,
    !!row?.voiceCold,
    !!row?.voicePostTreatment,
    !!row?.voiceWinBack
  ]);
}

function permKey(codes: string[]) {
  return codes.map((code) => String(code)).sort().join("\n");
}

function tagKey(rows: any[]) {
  return rows.map((row) => [row?.id || "", row?.label || "", row?.phrases || "", row?.explicitOnly ? "1" : "0"].join("\t")).join("\n");
}

function intakeKey(questions: any[], rules: any[]) {
  const questionText = questions.map((row) => [row?.id || "", row?.field || "", row?.label || "", row?.required ? "1" : "0"].join("\t")).join("\n");
  const ruleText = rules.map((row) => [row?.id || "", row?.label || "", row?.phrases || "", row?.required !== false ? "1" : "0", row?.medical ? "1" : "0"].join("\t")).join("\n");
  return questionText + "\n--\n" + ruleText;
}

function promoScheduleKey(form: { id: number | null; promotionId: string; mode: string; dayOfMonth: string; intervalDays: string; runOn: string; enabled: boolean }) {
  return fieldKey([form.id ?? "", form.promotionId, form.mode, form.dayOfMonth, form.intervalDays, form.runOn, form.enabled]);
}

function BusySpinner({ onDark }: { onDark?: boolean }) {
  return (
    <span
      className={`h-3.5 w-3.5 shrink-0 animate-spin rounded-full border-2 border-t-transparent ${onDark ? "border-slate-100" : "border-slate-950"}`}
      aria-hidden="true"
    />
  );
}

function BusyLine({ label }: { label: string }) {
  return (
    <div className="mt-3 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
      <span className="h-4 w-4 shrink-0 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
      <span>{label}<SavingDots /></span>
    </div>
  );
}

export default function App() {
  const [lang, setLang] = useState<Lang>("en");
  const [company, setCompany] = useState(sessionStorage.getItem("token") ? (sessionStorage.getItem("company") || "") : "");
  const [companyName, setCompanyName] = useState(sessionStorage.getItem("companyName") || "");
  const [logo, setLogo] = useState(sessionStorage.getItem("logo") || "");
  const [email, setEmail] = useState(sessionStorage.getItem("email") || "");
  const [tokenLabel, setTokenLabel] = useState(sessionStorage.getItem("tokenLabel") || "platform_tokens");
  const [pages, setPages] = useState<Page[]>(storedPages);
  const [colony, setColony] = useState(() => colonyCode(sessionStorage.getItem("colony"), sessionStorage.getItem("company")));
  const [colonyOpen, setColonyOpen] = useState("");
  const [page, setPage] = useState<Page>("dashboard");
  const [navOpen, setNavOpen] = useState(() => window.matchMedia("(min-width: 768px)").matches);
  const t = copy[lang];

  function choosePage(id: Page) {
    setPage(id);
    if (window.innerWidth < 768) setNavOpen(false);
  }

  useEffect(() => {
    if (pages.length > 0 && pages.indexOf(page) < 0) {
      setPage(pages[0]);
    }
  }, [pages, page]);

  function leave() {
    sessionStorage.removeItem("company");
    sessionStorage.removeItem("companyName");
    sessionStorage.removeItem("token");
    sessionStorage.removeItem("logo");
    sessionStorage.removeItem("email");
    sessionStorage.removeItem("tokenLabel");
    sessionStorage.removeItem("pages");
    sessionStorage.removeItem("tier");
    sessionStorage.removeItem("colony");
    setCompany("");
    setColony("sprout");
    setColonyOpen("");
    setCompanyName("");
    setLogo("");
    setEmail("");
    setTokenLabel("platform_tokens");
    setPages(nav.map((item) => item.id));
  }

  const visibleNav = nav.filter((item) => pages.indexOf(item.id) >= 0);
  const mark = logo || "";
  const bottomLogo = company.trim().toLowerCase() === "antcore" ? "" : mark;

  useEffect(() => {
    applyCompanyTab(company ? (companyName || company) : "", mark);
  }, [company, companyName, mark]);

  useEffect(() => {
    if (!colonyOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") setColonyOpen("");
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [colonyOpen]);

  useEffect(() => {
    if (!company) return;
    const sessionId = new URLSearchParams(window.location.search).get("session_id");
    if (!sessionId) return;
    let stopped = false;
    api("/api/billing/confirm?session_id=" + encodeURIComponent(sessionId))
      .then(() => {
        if (stopped) return;
        window.history.replaceState({}, "", window.location.pathname);
      })
      .catch(() => { /* a failed return leaves the address so it can be tried again */ });
    return () => { stopped = true; };
  }, [company]);

  useEffect(() => {
    if (!company) return;
    let minutes = Number(sessionStorage.getItem("idleMinutes"));
    if (!Number.isFinite(minutes) || minutes < 0) minutes = 10;
    let lastTouch = 0;
    let stopped = false;
    function mark() {
      sessionStorage.setItem("lastActivity", String(Date.now()));
    }
    async function kick() {
      if (stopped) return;
      stopped = true;
      const token = sessionStorage.getItem("token");
      sessionStorage.setItem("idleNotice", "1");
      if (token) {
        try {
          await fetch("/api/auth/logout", { method: "POST", headers: { Authorization: "Bearer " + token } });
        } catch {
          /* the screen still returns to sign-in */
        }
      }
      leave();
    }
    function check() {
      if (stopped || minutes <= 0) return;
      const last = Number(sessionStorage.getItem("lastActivity") || Date.now());
      if (Date.now() - last >= minutes * 60 * 1000) kick();
    }
    async function bump() {
      if (stopped) return;
      mark();
      const now = Date.now();
      if (now - lastTouch < 60000) return;
      lastTouch = now;
      const token = sessionStorage.getItem("token");
      if (!token) return;
      try {
        const res = await fetch("/api/auth/touch", { method: "POST", headers: { Authorization: "Bearer " + token } });
        if (res.status === 401) {
          kick();
          return;
        }
        if (!res.ok) return;
        const body = await res.json();
        const next = Number(body.idleMinutes);
        if (Number.isFinite(next) && next >= 0) {
          minutes = next;
          sessionStorage.setItem("idleMinutes", String(next));
        }
      } catch {
        /* a network miss does not sign the user out */
      }
    }
    mark();
    const timer = window.setInterval(check, 15000);
    const events = ["pointerdown", "keydown", "scroll", "touchstart"];
    events.forEach((name) => window.addEventListener(name, bump));
    function onEnd() { kick(); }
    window.addEventListener("funnelai-session-end", onEnd);
    const token = sessionStorage.getItem("token");
    if (token) {
      fetch("/api/auth/session", { headers: { Authorization: "Bearer " + token } })
        .then(async (res) => {
          if (stopped) return;
          if (res.status === 401) {
            kick();
            return;
          }
          if (!res.ok) return;
          const body = await res.json();
          const next = Number(body.idleMinutes);
          if (Number.isFinite(next) && next >= 0) {
            minutes = next;
            sessionStorage.setItem("idleMinutes", String(next));
          }
          if (Array.isArray(body.pages)) {
            const nextPages = nav.map((item) => item.id).filter((id) => body.pages.indexOf(id) >= 0);
            sessionStorage.setItem("pages", JSON.stringify(nextPages));
            setPages(nextPages.length > 0 ? nextPages : nav.map((item) => item.id));
          }
          const nextColony = colonyCode(body.colony, typeof body.company === "string" ? body.company : company);
          sessionStorage.setItem("colony", nextColony);
          setColony(nextColony);
          if (typeof body.email === "string" && body.email) {
            sessionStorage.setItem("email", body.email);
            setEmail(body.email);
          }
          if (typeof body.tokenLabel === "string" && body.tokenLabel) {
            sessionStorage.setItem("tokenLabel", body.tokenLabel);
            setTokenLabel(body.tokenLabel);
          }
        })
        .catch(() => { /* keep the stored limit */ });
    }
    return () => {
      stopped = true;
      window.clearInterval(timer);
      events.forEach((name) => window.removeEventListener(name, bump));
      window.removeEventListener("funnelai-session-end", onEnd);
    };
  }, [company]);

  if (!company) {
    return (
      <Login
        t={t}
        lang={lang}
        setLang={setLang}
        onIn={(code, name, nextLogo, nextPages) => {
          setCompany(code);
          setCompanyName(name);
          setLogo(nextLogo);
          setPages(nextPages);
          setEmail(sessionStorage.getItem("email") || "");
          setTokenLabel(sessionStorage.getItem("tokenLabel") || "platform_tokens");
          setColony(colonyCode(sessionStorage.getItem("colony"), code));
        }}
      />
    );
  }

  const itemClass = (id: Page, collapsed: boolean, soon?: boolean) =>
    `mb-1 rounded text-sm ${collapsed ? "flex w-10 flex-col items-center justify-center py-2" : "flex w-full items-center gap-2.5 px-3 py-2 text-left"} ${
      soon
        ? `text-slate-500 ${hoverSlate}`
        : page === id
          ? `bg-teal-900 text-white ${hoverActive}`
          : `text-slate-300 ${hoverSlate}`
    }`;

  const currentNav = nav.find((item) => item.id === page);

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
            <div className="mb-4 flex shrink-0 items-center justify-between gap-2">
              <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="h-8 max-w-[9.5rem] object-contain object-left" />
              <button
                type="button"
                className={"shrink-0 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate}
                aria-expanded={true}
                aria-label={t.collapse}
                onClick={() => setNavOpen(false)}
              >
                {t.collapse}
              </button>
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto">
              {visibleNav.map((item) => (
                <button key={item.id} type="button" className={itemClass(item.id, false, item.soon)} onClick={() => choosePage(item.id)}>
                  <span className="inline-flex shrink-0">
                    <NavGlyph id={item.id} />
                  </span>
                  <span className="min-w-0 break-words">{t[item.key]}</span>
                  {item.soon && <span className="ml-auto shrink-0 text-xs font-semibold text-amber-200">{t.soon}</span>}
                  {!item.soon && !item.r1 && <span className="ml-auto shrink-0 text-xs text-amber-300">{t.later}</span>}
                </button>
              ))}
              <div className="mt-6 flex gap-2">
                <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setLang("en")}>EN</button>
                <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setLang("ms")}>BM</button>
                <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setLang("zh")}>ZH</button>
              </div>
            </div>
            <div className="mt-3 shrink-0 border-t border-slate-800 pt-3">
              {bottomLogo ? <img src={bottomLogo} alt="Company logo" className="mb-2 max-h-14 max-w-full object-contain object-left" /> : null}
              <div className="text-[10px] font-semibold uppercase tracking-wide text-slate-500">{t.signedIn}</div>
              <div className="mt-1 break-all text-xs text-slate-100">{email || "—"}</div>
              <button
                type="button"
                className={"mt-2 inline-flex max-w-full truncate rounded-full bg-teal-700 px-2.5 py-1 text-left text-[11px] font-medium text-teal-50 " + hoverTealChip}
                onClick={() => setColonyOpen(colony)}
              >
                {colony} · {tokenLabel}
              </button>
              <button type="button" className="mt-3 block rounded px-1.5 py-0.5 text-left text-xs text-slate-300 transition-colors hover:bg-slate-800 hover:text-slate-100" onClick={leave}>
                {t.logout}
              </button>
            </div>
          </>
        ) : (
          <>
            <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="mb-2 h-6 w-10 object-contain object-left" />
            <button
              type="button"
              className={"mb-3 flex h-10 w-10 shrink-0 items-center justify-center rounded bg-slate-800 text-slate-100 " + hoverSlate}
              aria-expanded={false}
              aria-label={t.expand}
              onClick={() => setNavOpen(true)}
            >
              <MenuGlyph />
            </button>
            <div className="flex min-h-0 w-full flex-1 flex-col items-center overflow-y-auto">
              {visibleNav.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={itemClass(item.id, true, item.soon)}
                  aria-label={item.soon ? t[item.key] + " " + t.soon : t[item.key]}
                  title={item.soon ? t[item.key] + " · " + t.soon : t[item.key]}
                  onClick={() => choosePage(item.id)}
                >
                  <NavGlyph id={item.id} />
                  {item.soon && <span className="text-[9px] font-semibold leading-none text-amber-200">{t.soon}</span>}
                </button>
              ))}
              <div className="mt-4 flex flex-col gap-1">
                <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setLang("en")}>EN</button>
                <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setLang("ms")}>BM</button>
                <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setLang("zh")}>ZH</button>
              </div>
            </div>
            <div className="mt-3 flex w-full shrink-0 flex-col items-center border-t border-slate-800 pt-2">
              {bottomLogo ? <img src={bottomLogo} alt="Company logo" className="mb-1 h-8 w-8 object-contain" /> : null}
              <button
                type="button"
                className="mb-1 w-10 break-words rounded px-0.5 text-center text-[10px] font-medium leading-tight text-teal-200 transition-colors hover:bg-teal-900/60"
                onClick={() => setColonyOpen(colony)}
              >
                {colony}
              </button>
              <button type="button" className="w-10 break-words rounded text-center text-[10px] leading-tight text-slate-400 transition-colors hover:bg-slate-800 hover:text-slate-200" aria-label={t.logout} title={t.logout} onClick={leave}>
                {t.logout}
              </button>
            </div>
          </>
        )}
      </aside>
      <main className="min-w-0 flex-1 p-4 md:p-6">
        {currentNav && currentNav.soon ? (
          <section className="mx-auto max-w-lg py-16 text-center">
            <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="mx-auto h-8" />
            <h1 className="mt-6 text-2xl font-semibold">{t[currentNav.key]}</h1>
            <p className="mt-3 text-sm font-semibold uppercase tracking-wide text-amber-200">{t.soon}</p>
          </section>
        ) : (
          <>
            {page === "dashboard" && <Dashboard company={company} t={t} />}
            {page === "engine" && <EngineHub company={company} t={t} />}
            {page === "funnel" && <FunnelBuilder company={company} t={t} lang={lang} />}
            {page === "social" && <Social company={company} t={t} lang={lang} />}
            {page === "child" && <Child company={company} t={t} />}
            {page === "crm" && <Crm company={company} t={t} />}
            {page === "intake" && <Intake company={company} t={t} />}
            {page === "knowledge" && <Knowledge company={company} t={t} />}
            {page === "promoSchedule" && <PromoSchedulePage company={company} t={t} />}
            {page === "market" && <Marketplace company={company} t={t} />}
            {page === "analytics" && <Analytics company={company} t={t} />}
            {page === "billing" && <Billing company={company} t={t} />}
            {page === "users" && <UserConfig t={t} onColony={(code) => setColonyOpen(colonyCode(code))} />}
          </>
        )}
      </main>
      {colonyOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={() => setColonyOpen("")}>
          <div className="mt-16 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl" onClick={(event) => event.stopPropagation()}>
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-lg">{colonyPlan(t, colonyOpen).title}</h2>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 " + hoverSlate} aria-label="Close" onClick={() => setColonyOpen("")}>×</button>
            </div>
            <p className="mt-3 text-sm text-slate-300">{colonyPlan(t, colonyOpen).audience}</p>
            {colonyPlan(t, colonyOpen).tag ? <p className="mt-2 text-xs font-semibold uppercase tracking-wide text-teal-200">{colonyPlan(t, colonyOpen).tag}</p> : null}
            <ul className="mt-4 list-disc space-y-1 pl-5 text-sm text-slate-300">
              {colonyPlan(t, colonyOpen).points.map((point) => <li key={point}>{point}</li>)}
            </ul>
          </div>
        </div>
      )}
    </div>
  );
}

const MAX_LOGO_BYTES = 3 * 1024 * 1024;

function logoProblem(file: File | null) {
  if (!file) return "";
  const name = file.name.toLowerCase();
  const extOk = /\.(png|jpe?g|webp|gif)$/.test(name);
  const typeOk = file.type === "" || file.type === "image/png" || file.type === "image/jpeg" || file.type === "image/webp" || file.type === "image/gif";
  if (!extOk && !typeOk) return "Use a PNG, JPG, WEBP, or GIF logo.";
  if (file.size > MAX_LOGO_BYTES) return "Logo must be 3MB or smaller.";
  return "";
}

function Login({ t, onIn, lang, setLang }: { t: Record<string, string>; onIn: (code: string, name: string, logo: string, pages: Page[]) => void; lang: Lang; setLang: (l: Lang) => void }) {
  const [email, setEmail] = useState(() => localStorage.getItem("antcoreEmail") || "");
  const [password, setPassword] = useState("");
  const [remember, setRemember] = useState(() => !!localStorage.getItem("antcoreEmail"));
  const [logoFile, setLogoFile] = useState<File | null>(null);
  const [logoPreview, setLogoPreview] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const [idle] = useState(sessionStorage.getItem("idleNotice") === "1");
  useEffect(() => { sessionStorage.removeItem("idleNotice"); }, []);
  void lang;
  void setLang;

  const loginReady = email.trim() !== "" && password.trim() !== "";

  const logoInput = useRef<HTMLInputElement>(null);

  function onLogo(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files && event.target.files[0] ? event.target.files[0] : null;
    const problem = logoProblem(file);
    setLogoFile(file);
    setError(problem);
    if (problem || !file) {
      setLogoPreview("");
      return;
    }
    const reader = new FileReader();
    reader.onload = () => setLogoPreview(typeof reader.result === "string" ? reader.result : "");
    reader.readAsDataURL(file);
  }

  function clearLogo() {
    setLogoFile(null);
    setLogoPreview("");
    setError("");
    if (logoInput.current) logoInput.current.value = "";
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!loginReady) return;
    const problem = logoProblem(logoFile);
    if (problem) {
      setError(problem);
      return;
    }
    if (logoFile && logoFile.size > MAX_LOGO_BYTES) {
      setError("Logo must be 3MB or smaller.");
      return;
    }
    if (!action.start("login")) return;
    setError("");
    try {
      const session = await api("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email, password })
      });
      let nextLogo = session.logo || "";
      if (logoFile) {
        if (logoFile.size > MAX_LOGO_BYTES) {
          throw new Error("Logo must be 3MB or smaller.");
        }
        const data = new FormData();
        data.append("file", logoFile);
        await api("/api/auth/logo", {
          method: "POST",
          headers: { Authorization: "Bearer " + (session.token || "") },
          body: data
        });
        nextLogo = "/api/auth/logo/" + encodeURIComponent(session.company) + "?v=" + Date.now();
      }
      const nextPages = Array.isArray(session.pages)
        ? nav.map((item) => item.id).filter((id) => session.pages.indexOf(id) >= 0)
        : nav.map((item) => item.id);
      sessionStorage.setItem("company", session.company);
      sessionStorage.setItem("companyName", session.name || "");
      sessionStorage.setItem("token", session.token || "");
      sessionStorage.setItem("logo", nextLogo);
      sessionStorage.setItem("email", session.email || email.trim());
      sessionStorage.setItem("tokenLabel", session.tokenLabel || "platform_tokens");
      sessionStorage.setItem("pages", JSON.stringify(nextPages));
      sessionStorage.setItem("idleMinutes", String(Number(session.idleMinutes) >= 0 ? session.idleMinutes : 10));
      sessionStorage.setItem("colony", colonyCode(session.colony, session.company));
      sessionStorage.removeItem("idleNotice");
      if (remember) localStorage.setItem("antcoreEmail", email.trim());
      else localStorage.removeItem("antcoreEmail");
      onIn(session.company, session.name || "", nextLogo, nextPages);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot reach antcore");
    } finally {
      action.finish();
    }
  }

  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-[#03060c]/80 p-4 backdrop-blur-md">
      <form onSubmit={submit} className="relative max-h-[calc(100vh-2rem)] w-full max-w-[420px] overflow-y-auto rounded-3xl border border-[#d8b46a]/20 bg-gradient-to-b from-[#101c35] to-[#081022] px-8 py-9 shadow-[0_40px_80px_-20px_rgba(0,0,0,.7)]">
        <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="mx-auto mb-6 h-8" />
        <h1 className="text-center font-serif text-3xl font-medium text-[#f4eee2]">Welcome back</h1>
        <p className="mb-6 mt-2 text-center text-sm text-[#a9b0bf]">Sign in to your Antcore workspace</p>
        {idle && <p className="mb-3 text-center text-sm text-amber-200">{t.idleSignedOut}</p>}
        <label className="mb-1.5 block text-sm text-[#a9b0bf]" htmlFor="signin-email">Email</label>
        <input id="signin-email" className="w-full rounded-xl border border-white/10 bg-transparent px-3 py-2.5 text-[#f4eee2] outline-none focus:border-[#d8b46a]" type="email" autoComplete="email" placeholder="you@company.com" value={email} onChange={(e) => setEmail(e.target.value)} />
        <label className="mb-1.5 mt-3.5 block text-sm text-[#a9b0bf]" htmlFor="signin-password">Password</label>
        <input id="signin-password" className="w-full rounded-xl border border-white/10 bg-transparent px-3 py-2.5 text-[#f4eee2] outline-none focus:border-[#d8b46a]" type="password" autoComplete="current-password" placeholder="••••••••" value={password} onChange={(e) => setPassword(e.target.value)} />
        <label className="mb-1.5 mt-3.5 block text-sm text-[#a9b0bf]" htmlFor="signin-logo">Company logo</label>
        <div className="rounded-xl border border-dashed border-[#d8b46a]/50 bg-white/5 px-3 py-3">
          <input ref={logoInput} id="signin-logo" className="block w-full text-sm text-[#f4eee2] file:mr-3 file:rounded-full file:border-0 file:bg-[#d8b46a] file:px-3 file:py-1.5 file:text-sm file:font-semibold file:text-[#1a1206]" type="file" accept="image/png,image/jpeg,image/webp,image/gif,.png,.jpg,.jpeg,.webp,.gif" aria-describedby="signin-logo-hint" onChange={onLogo} />
          <p id="signin-logo-hint" className="mt-2 text-xs text-[#a9b0bf]">PNG, JPG, WEBP, or GIF. 3MB or smaller.</p>
          {logoPreview ? <img src={logoPreview} alt="Company logo preview" className="mt-2 h-12 max-w-full object-contain object-left" /> : null}
          {logoFile ? <button type="button" className="mt-2 text-xs text-[#f1dba4]" onClick={clearLogo}>Remove logo</button> : null}
        </div>
        <div className="mt-3 flex items-center justify-between text-sm text-[#a9b0bf]">
          <label className="flex items-center gap-2">
            <input type="checkbox" className="h-4 w-4 accent-[#d8b46a]" checked={remember} onChange={(e) => setRemember(e.target.checked)} />
            Remember me
          </label>
          <a className="text-[#f1dba4]" href="/landing.html#access">No account?</a>
        </div>
        <button className="mt-5 inline-flex w-full items-center justify-center gap-2 rounded-full bg-gradient-to-br from-[#f6e2ad] via-[#d8b46a] to-[#9c7838] px-4 py-3 text-sm font-semibold text-[#1a1206] transition hover:brightness-110 disabled:opacity-70" type="submit" disabled={!loginReady || action.busy !== ""}>
          {action.busy === "login" && <BusySpinner />}
          {action.busy === "login" ? t.actionSigningIn : "Sign in"}
          {action.busy === "login" && <SavingDots />}
        </button>
        {error && <p className="mt-3 min-h-[1.3em] text-center text-sm text-[#f0a08c]" role="alert">{error}</p>}
      </form>
    </div>
  );
}

function useDirectoryTable() {
  const [filter, setFilter] = useState("");
  const [sortKey, setSortKey] = useState("");
  const [sortDir, setSortDir] = useState<"asc" | "desc">("asc");
  function toggle(key: string) {
    setSortKey((current) => {
      if (current === key) {
        setSortDir((dir) => (dir === "asc" ? "desc" : "asc"));
        return current;
      }
      setSortDir("asc");
      return key;
    });
  }
  return { filter, setFilter, sortKey, sortDir, toggle };
}

function sortFilter(rows: any[], table: { filter: string; sortKey: string; sortDir: "asc" | "desc" }, textOf: (row: any) => string, valueOf: (row: any, key: string) => string) {
  const needle = table.filter.trim().toLowerCase();
  const matched = rows.filter((row) => !needle || textOf(row).toLowerCase().indexOf(needle) >= 0);
  if (!table.sortKey) return matched;
  const dir = table.sortDir === "asc" ? 1 : -1;
  return matched.slice().sort((a, b) => {
    const av = valueOf(a, table.sortKey).toLowerCase();
    const bv = valueOf(b, table.sortKey).toLowerCase();
    if (av < bv) return -1 * dir;
    if (av > bv) return 1 * dir;
    return 0;
  });
}

function SortHead({ label, column, table }: { label: string; column: string; table: { sortKey: string; sortDir: "asc" | "desc"; toggle: (key: string) => void } }) {
  const mark = table.sortKey === column ? (table.sortDir === "asc" ? " ↑" : " ↓") : "";
  return (
    <th className="px-2 py-2 text-left font-medium">
      <button type="button" className="text-xs uppercase tracking-wide text-slate-400 transition-colors hover:text-slate-200" onClick={() => table.toggle(column)}>
        {label}{mark}
      </button>
    </th>
  );
}

const ACCOUNT_ROLES = ["owner", "staff", "admin"];

function accountRoleLabel(code: string, t: Record<string, string>) {
  if (code === "owner") return t.roleOwner || "Owner";
  if (code === "staff") return t.roleStaff || "Staff";
  if (code === "admin") return t.roleAdmin || "Admin";
  return code;
}

function accountRoleOptionLabel(row: { code: string; name?: string }, t: Record<string, string>) {
  if (ACCOUNT_ROLES.indexOf(row.code) >= 0) return accountRoleLabel(row.code, t);
  return row.name || row.code;
}

function accountRoles(rows: any[], companyCode: string, current?: string) {
  return rows
    .filter((row) => row.company === companyCode && (ACCOUNT_ROLES.indexOf(row.code) >= 0 || (!!current && row.code === current)))
    .slice()
    .sort((a, b) => {
      const ai = ACCOUNT_ROLES.indexOf(a.code);
      const bi = ACCOUNT_ROLES.indexOf(b.code);
      return (ai < 0 ? 99 : ai) - (bi < 0 ? 99 : bi);
    });
}

function shownRoles(row: any, t: Record<string, string>) {
  const codes = Array.isArray(row.roles) && row.roles.length ? row.roles : (row.role ? [row.role] : []);
  return codes.map((code: string) => accountRoleLabel(code, t)).join(", ");
}

function UserConfig({ t, onColony }: { t: Record<string, string>; onColony: (code: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [tab, setTab] = useState<"company" | "role" | "permission" | "user">("company");
  const [companyCode, setCompanyCode] = useState("");
  const [companyName, setCompanyName] = useState("");
  const [roleCompany, setRoleCompany] = useState("");
  const [roleCode, setRoleCode] = useState("");
  const [roleName, setRoleName] = useState("");
  const [selectedRole, setSelectedRole] = useState<number | "">("");
  const [checks, setChecks] = useState<string[]>([]);
  const [login, setLogin] = useState("");
  const [person, setPerson] = useState("");
  const [password, setPassword] = useState("");
  const [userCompany, setUserCompany] = useState("");
  const [userRole, setUserRole] = useState("");
  const [permSnap, setPermSnap] = useState("");
  const [editCompany, setEditCompany] = useState<{ code: string; name: string; base: string } | null>(null);
  const [editRole, setEditRole] = useState<{ id: number; name: string; base: string } | null>(null);
  const [editUser, setEditUser] = useState<{ login: string; name: string; baseName: string; password: string; company: string; baseCompany: string; role: string; baseRole: string; lastOwner: boolean } | null>(null);
  const companyTable = useDirectoryTable();
  const roleTable = useDirectoryTable();
  const permTable = useDirectoryTable();
  const userTable = useDirectoryTable();
  const action = useActionLock();
  const companyDirty = companyCode.trim() !== "" && companyName.trim() !== "";
  const roleDirty = roleCompany.trim() !== "" && roleCode.trim() !== "" && roleName.trim() !== "";
  const userDirty = login.trim() !== "" && person.trim() !== "" && password.trim() !== "" && userCompany.trim() !== "" && userRole.trim() !== "";
  const permDirty = permKey(checks) !== permSnap;
  const companyEditDirty = !!editCompany && editCompany.name.trim() !== "" && editCompany.name.trim() !== editCompany.base;
  const roleEditDirty = !!editRole && editRole.name.trim() !== "" && editRole.name.trim() !== editRole.base;
  const userEditDirty = !!editUser && editUser.name.trim() !== "" && editUser.company.trim() !== "" && editUser.role.trim() !== "" && (
    editUser.name.trim() !== editUser.baseName || editUser.password !== "" || editUser.company !== editUser.baseCompany || editUser.role !== editUser.baseRole
  );

  async function load() {
    setData(await api("/api/admin/directory"));
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, []);
  useEffect(() => {
    const list = data?.companies || [];
    if (list.length === 1) {
      setUserCompany((current) => current || list[0].code);
    }
  }, [data]);

  const companies = data?.companies || [];
  const roles = data?.roles || [];
  const permissions = data?.permissions || [];
  const users = data?.users || [];
  const role = roles.find((row: any) => row.id === selectedRole);
  const companyRoles = accountRoles(roles, userCompany);
  const editRoles = accountRoles(roles, editUser ? editUser.company : "", editUser ? editUser.role : "")
    .filter((row: any) => !editUser || !editUser.lastOwner || row.code === "owner");

  async function save(key: string, path: string, method: string, body: unknown, clear: () => void) {
    if (!action.start(key)) return;
    setError("");
    setNote("");
    try {
      await api(path, body == null
        ? { method }
        : { method, headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
      clear();
      setNote(t.usersSaved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Save failed");
    } finally {
      action.finish();
    }
  }

  function remove(key: string, path: string) {
    if (!window.confirm(t.usersDelete + "?")) return;
    save(key, path, "DELETE", null, () => {
      setEditCompany(null);
      setEditRole(null);
      setEditUser(null);
    });
  }

  function openRole(row: any) {
    const id = Number(row.id);
    const nextChecks = Array.isArray(row.permissions) ? row.permissions.slice() : [];
    setSelectedRole(id);
    setChecks(nextChecks);
    setPermSnap(permKey(nextChecks));
  }

  const companyRows = sortFilter(companies, companyTable, (row) => [row.name, row.code, colonyCode(row.colony, row.code)].join(" "), (row, key) => key === "colony" ? colonyCode(row.colony, row.code) : String(row[key] || ""));
  const roleRows = sortFilter(roles, roleTable, (row) => [row.companyName, row.name, row.code].join(" "), (row, key) => String(row[key] || ""));
  const permRows = sortFilter(roles, permTable, (row) => [row.companyName, row.name, (row.permissions || []).join(" ")].join(" "), (row, key) => key === "permissions" ? (row.permissions || []).join(", ") : String(row[key] || ""));
  const userRows = sortFilter(users, userTable, (row) => [row.name, row.login, row.companyName, shownRoles(row, t)].join(" "), (row, key) => key === "roles" ? shownRoles(row, t) : String(row[key] || ""));

  const tabClass = (id: string) => "rounded-full px-3 py-1 text-sm " + (tab === id ? "bg-teal-800 text-white " + hoverTealChip : "text-slate-300 " + hoverSlate);

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-semibold">{t.usersTitle}</h1>
      <div className="flex flex-wrap gap-2 border-b border-slate-800 pb-3">
        <button type="button" className={tabClass("company")} onClick={() => setTab("company")}>{t.usersCompany}</button>
        <button type="button" className={tabClass("role")} onClick={() => setTab("role")}>{t.usersRole}</button>
        <button type="button" className={tabClass("permission")} onClick={() => setTab("permission")}>{t.usersPermission}</button>
        <button type="button" className={tabClass("user")} onClick={() => setTab("user")}>{t.usersCreate}</button>
      </div>
      {error && <p className="text-sm text-red-300">{error}</p>}
      {note && <p className="text-sm text-teal-300">{note}</p>}

      {tab === "company" && (
        <div>
          <form className="grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!companyDirty) return; save("company", "/api/admin/companies", "POST", { code: companyCode, name: companyName }, () => { setCompanyCode(""); setCompanyName(""); }); }}>
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersCode} value={companyCode} onChange={(e) => setCompanyCode(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersName} value={companyName} onChange={(e) => setCompanyName(e.target.value)} />
            <button className={"inline-flex w-fit items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!companyDirty || action.busy !== ""}>
              {action.busy === "company" && <BusySpinner onDark />}
              {action.busy === "company" ? t.knowledgeSaving : t.usersSave}
              {action.busy === "company" && <SavingDots />}
            </button>
          </form>
          {action.busy === "company" && <BusyLine label={t.knowledgeSaving} />}
          <input className="mt-4 w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={companyTable.filter} onChange={(e) => companyTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersName} column="name" table={companyTable} />
                  <SortHead label={t.usersCode} column="code" table={companyTable} />
                  <SortHead label={t.usersColony} column="colony" table={companyTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {companyRows.map((row: any) => (
                  <tr key={row.code} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2">{row.code}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"rounded bg-teal-900 px-1.5 py-0.5 text-[10px] font-medium text-teal-100 " + hoverTealChip} onClick={() => onColony(colonyCode(row.colony, row.code))}>
                        {colonyPlan(t, colonyCode(row.colony, row.code)).title}
                      </button>
                    </td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setEditCompany({ code: row.code, name: row.name || "", base: row.name || "" })}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800" disabled={action.busy !== ""} onClick={() => remove("company-delete", "/api/admin/companies/" + encodeURIComponent(row.code))}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {companyRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editCompany && (
            <form className="mt-3 flex flex-wrap items-center gap-2" onSubmit={(event) => { event.preventDefault(); if (!companyEditDirty) return; save("company-edit", "/api/admin/companies/" + encodeURIComponent(editCompany.code), "PUT", { name: editCompany.name }, () => setEditCompany(null)); }}>
              <span className="text-sm text-slate-400">{editCompany.code}</span>
              <input className="rounded bg-slate-900 p-2" value={editCompany.name} onChange={(e) => setEditCompany({ ...editCompany, name: e.target.value })} />
              <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!companyEditDirty || action.busy !== ""}>
                {action.busy === "company-edit" && <BusySpinner onDark />}
                {action.busy === "company-edit" ? t.knowledgeSaving : t.usersSave}
                {action.busy === "company-edit" && <SavingDots />}
              </button>
              <button type="button" className={"rounded bg-slate-800 px-3 py-2 " + hoverSlate} onClick={() => setEditCompany(null)}>{t.usersCancel}</button>
            </form>
          )}
          {action.busy === "company-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}

      {tab === "role" && (
        <div>
          <form className="grid gap-2 sm:grid-cols-3" onSubmit={(event) => { event.preventDefault(); if (!roleDirty) return; save("role", "/api/admin/roles", "POST", { company: roleCompany, code: roleCode, name: roleName }, () => { setRoleCompany(""); setRoleCode(""); setRoleName(""); }); }}>
            <select className="rounded bg-slate-900 p-2" value={roleCompany} onChange={(e) => setRoleCompany(e.target.value)}>
              <option value="">{t.usersCompany}</option>
              {companies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
            </select>
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersCode} value={roleCode} onChange={(e) => setRoleCode(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersName} value={roleName} onChange={(e) => setRoleName(e.target.value)} />
            <button className={"inline-flex w-fit items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!roleDirty || action.busy !== ""}>
              {action.busy === "role" && <BusySpinner onDark />}
              {action.busy === "role" ? t.knowledgeSaving : t.usersSave}
              {action.busy === "role" && <SavingDots />}
            </button>
          </form>
          {action.busy === "role" && <BusyLine label={t.knowledgeSaving} />}
          <input className="mt-4 w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={roleTable.filter} onChange={(e) => roleTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersCompany} column="companyName" table={roleTable} />
                  <SortHead label={t.usersName} column="name" table={roleTable} />
                  <SortHead label={t.usersCode} column="code" table={roleTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {roleRows.map((row: any) => (
                  <tr key={row.id} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.companyName}</td>
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2">{row.code}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setEditRole({ id: row.id, name: row.name || "", base: row.name || "" })}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800 disabled:opacity-40" disabled={!!row.locked || !!row.builtin || action.busy !== ""} onClick={() => remove("role-delete", "/api/admin/roles/" + row.id)}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {roleRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editRole && (
            <form className="mt-3 flex flex-wrap items-center gap-2" onSubmit={(event) => { event.preventDefault(); if (!roleEditDirty) return; save("role-edit", "/api/admin/roles/" + editRole.id, "PUT", { name: editRole.name }, () => setEditRole(null)); }}>
              <input className="rounded bg-slate-900 p-2" value={editRole.name} onChange={(e) => setEditRole({ ...editRole, name: e.target.value })} />
              <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!roleEditDirty || action.busy !== ""}>
                {action.busy === "role-edit" && <BusySpinner onDark />}
                {action.busy === "role-edit" ? t.knowledgeSaving : t.usersSave}
                {action.busy === "role-edit" && <SavingDots />}
              </button>
              <button type="button" className={"rounded bg-slate-800 px-3 py-2 " + hoverSlate} onClick={() => setEditRole(null)}>{t.usersCancel}</button>
            </form>
          )}
          {action.busy === "role-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}

      {tab === "permission" && (
        <div>
          <input className="w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={permTable.filter} onChange={(e) => permTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersCompany} column="companyName" table={permTable} />
                  <SortHead label={t.usersRole} column="name" table={permTable} />
                  <SortHead label={t.usersPermission} column="permissions" table={permTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {permRows.map((row: any) => (
                  <tr key={row.id} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.companyName}</td>
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2 text-slate-300">{(row.permissions || []).join(", ") || "—"}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => openRole(row)}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800 disabled:opacity-40" disabled={!!row.locked || !(row.permissions || []).length || action.busy !== ""} onClick={() => { if (row.locked || !window.confirm(t.usersDelete + "?")) return; save("permissions", "/api/admin/roles/" + row.id + "/permissions", "PUT", { permissions: [] }, () => { setChecks([]); setPermSnap(permKey([])); setSelectedRole(""); }); }}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {permRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {role && (
            <div className="mt-4 space-y-2">
              {role.locked && <p className="text-sm text-slate-400">{t.usersLocked}</p>}
              <div className="grid gap-2 sm:grid-cols-2">
                {permissions.map((item: any) => (
                  <label key={item.code} className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={role.locked || checks.indexOf(item.code) >= 0}
                      disabled={role.locked}
                      onChange={() => setChecks(checks.indexOf(item.code) >= 0 ? checks.filter((code) => code !== item.code) : checks.concat(item.code))}
                    />
                    {t[item.code] || item.code}
                  </label>
                ))}
              </div>
              {!role.locked && (
                <>
                  <button type="button" className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} disabled={!permDirty || action.busy !== ""} onClick={() => { if (!permDirty) return; save("permissions", "/api/admin/roles/" + role.id + "/permissions", "PUT", { permissions: checks }, () => setPermSnap(permKey(checks))); }}>
                    {action.busy === "permissions" && <BusySpinner onDark />}
                    {action.busy === "permissions" ? t.knowledgeSaving : t.usersSave}
                    {action.busy === "permissions" && <SavingDots />}
                  </button>
                  {action.busy === "permissions" && <BusyLine label={t.knowledgeSaving} />}
                </>
              )}
            </div>
          )}
        </div>
      )}

      {tab === "user" && (
        <div>
          <form className="grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!userDirty) return; save("user", "/api/admin/users", "POST", { login, name: person, password, company: userCompany, role: userRole }, () => { setLogin(""); setPerson(""); setPassword(""); setUserCompany(""); setUserRole(""); }); }}>
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersLogin} value={login} onChange={(e) => setLogin(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersName} value={person} onChange={(e) => setPerson(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" type="password" placeholder={t.usersPassword} value={password} onChange={(e) => setPassword(e.target.value)} />
            <select className="rounded bg-slate-900 p-2" value={userCompany} onChange={(e) => { setUserCompany(e.target.value); setUserRole(""); }}>
              <option value="">{t.usersCompany}</option>
              {companies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
            </select>
            <select className="rounded bg-slate-900 p-2" value={userRole} onChange={(e) => setUserRole(e.target.value)}>
              <option value="">{t.usersRole}</option>
              {companyRoles.map((row: any) => <option key={row.id} value={row.code}>{accountRoleOptionLabel(row, t)}</option>)}
            </select>
            <button className={"inline-flex w-fit items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!userDirty || action.busy !== ""}>
              {action.busy === "user" && <BusySpinner onDark />}
              {action.busy === "user" ? t.knowledgeSaving : t.usersSave}
              {action.busy === "user" && <SavingDots />}
            </button>
          </form>
          {action.busy === "user" && <BusyLine label={t.knowledgeSaving} />}
          <input className="mt-4 w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={userTable.filter} onChange={(e) => userTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersName} column="name" table={userTable} />
                  <SortHead label={t.usersLogin} column="login" table={userTable} />
                  <SortHead label={t.usersCompany} column="companyName" table={userTable} />
                  <SortHead label={t.usersRole} column="roles" table={userTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {userRows.map((row: any) => (
                  <tr key={row.login} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2">{row.login}</td>
                    <td className="px-2 py-2">{row.companyName}</td>
                    <td className="px-2 py-2">{shownRoles(row, t)}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setEditUser({ login: row.login, name: row.name || "", baseName: row.name || "", password: "", company: row.company || "", baseCompany: row.company || "", role: row.role || (row.roles || [])[0] || "", baseRole: row.role || (row.roles || [])[0] || "", lastOwner: !!row.lastOwner })}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800 disabled:opacity-40" title={row.lastOwner ? t.usersKeepOwner : undefined} disabled={!!row.lastOwner || action.busy !== ""} onClick={() => { if (row.lastOwner) return; remove("user-delete", "/api/admin/users?login=" + encodeURIComponent(row.login)); }}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {userRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={5}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editUser && (
            <form className="mt-3 grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!userEditDirty) return; save("user-edit", "/api/admin/users", "PUT", { login: editUser.login, name: editUser.name, password: editUser.password, company: editUser.company, role: editUser.role }, () => setEditUser(null)); }}>
              <div className="text-sm text-slate-400 sm:col-span-2">{editUser.login}</div>
              <input className="rounded bg-slate-900 p-2" value={editUser.name} onChange={(e) => setEditUser({ ...editUser, name: e.target.value })} />
              <input className="rounded bg-slate-900 p-2" type="password" placeholder={t.usersPassword} value={editUser.password} onChange={(e) => setEditUser({ ...editUser, password: e.target.value })} />
              <select className="rounded bg-slate-900 p-2 disabled:opacity-70" value={editUser.company} disabled={editUser.lastOwner} onChange={(e) => setEditUser({ ...editUser, company: e.target.value, role: "" })}>
                <option value="">{t.usersCompany}</option>
                {companies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
              </select>
              <select className="rounded bg-slate-900 p-2" value={editUser.role} onChange={(e) => setEditUser({ ...editUser, role: e.target.value })}>
                <option value="">{t.usersRole}</option>
                {editRoles.map((row: any) => <option key={row.id} value={row.code}>{accountRoleOptionLabel(row, t)}</option>)}
              </select>
              {editUser.lastOwner && <p className="text-sm text-slate-400 sm:col-span-2">{t.usersKeepOwner}</p>}
              <div className="flex gap-2">
                <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!userEditDirty || action.busy !== ""}>
                  {action.busy === "user-edit" && <BusySpinner onDark />}
                  {action.busy === "user-edit" ? t.knowledgeSaving : t.usersSave}
                  {action.busy === "user-edit" && <SavingDots />}
                </button>
                <button type="button" className={"rounded bg-slate-800 px-3 py-2 " + hoverSlate} onClick={() => setEditUser(null)}>{t.usersCancel}</button>
              </div>
            </form>
          )}
          {action.busy === "user-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}
    </section>
  );
}

function shown(value: unknown) {
  if (value == null) return "";
  return String(value);
}

function activityTime(value: unknown) {
  if (value == null || String(value).trim() === "") return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return String(value);
  const pad = (n: number) => String(n).padStart(2, "0");
  return date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate())
    + " " + pad(date.getHours()) + ":" + pad(date.getMinutes());
}

function conversationSessions(rows: any[]) {
  const order: string[] = [];
  const grouped = new Map<string, any>();
  rows.forEach((row) => {
    const key = String(row.waUser || row.contact || row.name || "");
    if (!key) return;
    if (!grouped.has(key)) {
      order.push(key);
      grouped.set(key, {
        key,
        name: row.name,
        contact: row.contact,
        status: row.status,
        handover: row.handover,
        time: row.time,
        facts: row,
        messages: []
      });
    }
    grouped.get(key).messages.push(row);
  });
  return order.map((key) => {
    const session = grouped.get(key);
    session.messages = session.messages.slice().reverse();
    return session;
  });
}

function sessionStatus(session: any, t: Record<string, string>) {
  if (session.handover) return t.handedToHuman;
  const status = String(session.status || "NEW").toLowerCase().replace(/_/g, " ");
  return status;
}

function sessionWaUser(session: any) {
  const fromFacts = session && session.facts ? session.facts.waUser : "";
  return String(fromFacts || (session && session.key) || "").trim();
}

function conversationBubbles(row: any) {
  const bubbles: { side: string; text: string; cacheHit: boolean; tokens: number }[] = [];
  const question = shown(row.question);
  if (question && question !== "[staff]") {
    bubbles.push({ side: "user", text: question, cacheHit: false, tokens: 0 });
  }
  const answer = shown(row.answer).replace(/^\[staff\]\s*/, "");
  if (answer) {
    bubbles.push({
      side: row.staff ? "staff" : "bot",
      text: answer,
      cacheHit: row.cacheHit === true,
      tokens: Number(row.tokens) || 0
    });
  }
  return bubbles;
}

function CapturedFacts({ session, t }: { session: any; t: Record<string, string> }) {
  const facts = [
    [t.bookingName, session.facts.name],
    [t.bookingContact, session.facts.contact],
    [t.conversationInterest, session.facts.interest],
    [t.bookingConcern, session.facts.mainConcern],
    [t.bookingDate, session.facts.preferredDate],
    [t.conversationTime, session.facts.preferredTime],
    [t.bookingIc, session.facts.ic],
    [t.bookingOccupation, session.facts.occupation],
    [t.bookingBudget, session.facts.budget],
    [t.bookingFound, session.facts.referralSource],
    [t.bookingVisit, session.facts.visitType],
    [t.bookingPrevious, session.facts.previousTreatments]
  ].filter((pair) => shown(pair[1]) !== "");
  if (facts.length === 0) return null;
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-950/60 p-3">
      <div className="text-xs uppercase tracking-wide text-slate-500">{t.capturedData} ({facts.length})</div>
      <div className="mt-2 flex flex-wrap gap-2">
        {facts.map((pair) => (
          <div key={pair[0]} className="min-w-[8rem] rounded-lg bg-slate-900 px-2 py-1">
            <div className="text-[10px] uppercase tracking-wide text-slate-500">{pair[0]}</div>
            <div className="text-sm text-slate-100">{shown(pair[1])}</div>
          </div>
        ))}
      </div>
    </div>
  );
}

function Dashboard({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [step, setStep] = useState("");
  const [openRow, setOpenRow] = useState<number | null>(null);
  const [sessionKey, setSessionKey] = useState("");
  const [replyText, setReplyText] = useState("");
  const [threadBusy, setThreadBusy] = useState<"" | "reply" | "handover" | "handback">("");
  const [threadError, setThreadError] = useState("");
  const companyRef = useRef(company);
  companyRef.current = company;

  useEffect(() => {
    setSessionKey("");
    setReplyText("");
    setThreadError("");
    setThreadBusy("");
    api("/api/dashboard/" + company).then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);

  useEffect(() => {
    if (!step) return;
    function onKey(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      if (openRow != null) setOpenRow(null);
      else setStep("");
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [step, openRow]);

  if (error) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;
  const counts = data.funnel?.counts || {};
  const labels = data.funnel?.labels || {};
  const sessions = conversationSessions(data.activity || []);
  const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;

  async function reloadConversation(keepKey: string, forCompany: string) {
    const next = await api("/api/dashboard/" + forCompany);
    if (companyRef.current !== forCompany) return;
    setSessionKey(keepKey);
    setData(next);
  }

  async function sendStaffReply(event: FormEvent) {
    event.preventDefault();
    if (!selected || threadBusy) return;
    const text = replyText.trim();
    if (!text) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("reply");
    setSessionKey(keepKey);
    try {
      await api("/api/inbox/" + forCompany + "/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser, text })
      });
      if (companyRef.current !== forCompany) return;
      setReplyText("");
      await reloadConversation(keepKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  async function handToPerson() {
    if (!selected || threadBusy) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("handover");
    setSessionKey(keepKey);
    try {
      await api("/api/leads/" + forCompany + "/" + encodeURIComponent(waUser) + "/handover", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ active: true })
      });
      await reloadConversation(keepKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  async function handBackToBot() {
    if (!selected || threadBusy) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("handback");
    setSessionKey(keepKey);
    try {
      await api("/api/inbox/" + forCompany + "/handover/clear", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser })
      });
      await reloadConversation(keepKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  const threadStatus = threadBusy === "reply"
    ? t.conversationReplying
    : threadBusy === "handover"
      ? t.conversationHandOver
      : threadBusy === "handback"
        ? t.conversationHandBack
        : "";
  const platforms = data.platforms || [];
  const people = (data.funnelPeople || []).filter((row: any) => row.step === step);
  const stepTitle = step ? (t[funnelCopyKey(step)] || labels[step] || step) : "";
  const person = openRow != null ? people[openRow] : null;
  const leads = Number(data.leadCount);
  const conversion = !Number.isFinite(leads) || leads <= 0
    ? 0
    : (Number.isFinite(Number(data.conversionPercent)) ? String(data.conversionPercent) + "%" : 0);
  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.dashboard}</h1>
      <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <Card label={t.totalLeads} value={data.leadCount} />
        <Card label={t.conversion} value={conversion} hint={t.conversionBasis} />
        <Card
          label={t.revenue}
          value={data.revenueStored === true ? data.revenue : 0}
          hint={data.revenueStored === true ? undefined : t.revenueNote}
        />
        <Card label={t.aiToday} value={data.aiActionsToday == null ? 0 : data.aiActionsToday} />
      </div>
      <h2 className="mt-6 text-lg">{t.funnelPerformance}</h2>
      <div className="mt-2 grid grid-cols-2 gap-2 text-sm md:grid-cols-5">
        {Object.keys(counts).map((id) => (
          <button
            key={id}
            type="button"
            aria-pressed={step === id}
            className={`min-w-0 break-words rounded-xl border p-3 text-left ${step === id ? `border-teal-400 bg-teal-950 ${hoverActive}` : `border-slate-800 bg-[#101624] ${hoverSlate}`}`}
            onClick={() => {
              setOpenRow(null);
              setStep(step === id ? "" : id);
            }}
          >
            {t[funnelCopyKey(id)] || labels[id] || id}
            <div className="text-lg">{counts[id]}</div>
          </button>
        ))}
      </div>
      {step && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => { setOpenRow(null); setStep(""); }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={stepTitle}
            className="mt-8 w-full max-w-3xl rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <h3 className="text-lg text-slate-100">{stepTitle}</h3>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => { setOpenRow(null); setStep(""); }}
              >
                ×
              </button>
            </div>
            {people.length === 0 && <p className="mt-4 text-sm text-slate-500">{t.funnelEmpty}</p>}
            {people.length > 0 && (
              <div className="mt-3 overflow-x-auto">
                <table className="w-full min-w-[36rem] border-collapse text-left text-sm">
                  <thead>
                    <tr className="text-xs text-slate-500">
                      <th className="px-3 py-2 font-medium">{t.bookingName}</th>
                      <th className="px-3 py-2 font-medium">{t.bookingContact}</th>
                      <th className="px-3 py-2 font-medium">{t.funnelWhen}</th>
                      <th className="px-3 py-2 font-medium">{t.funnelNote}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {people.map((row: any, i: number) => (
                      <tr
                        key={i}
                        className="cursor-pointer border-t border-slate-800 hover:bg-slate-900"
                        onClick={() => setOpenRow(i)}
                      >
                        <td className="px-3 py-2">{shown(row.name)}</td>
                        <td className="px-3 py-2">{shown(row.contact)}</td>
                        <td className="whitespace-nowrap px-3 py-2">{activityTime(row.time)}</td>
                        <td className="px-3 py-2">{shown(row.note || row.preferredDate)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}
      {person && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setOpenRow(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={shown(person.name)}
            className="mt-16 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 className="text-lg text-slate-100">{shown(person.name)}</h3>
                <p className="text-sm text-slate-400">{shown(person.contact)}</p>
                <p className="text-xs text-slate-500">{activityTime(person.time)}</p>
              </div>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => setOpenRow(null)}
              >
                ×
              </button>
            </div>
            <dl className="mt-4 grid gap-3 text-sm sm:grid-cols-2">
              <div><dt className="text-xs text-slate-500">{t.bookingIc}</dt><dd className="break-words">{shown(person.ic)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingDate}</dt><dd className="break-words">{shown(person.preferredDate)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingConcern}</dt><dd className="break-words">{shown(person.mainConcern)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingOccupation}</dt><dd className="break-words">{shown(person.occupation)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingBudget}</dt><dd className="break-words">{shown(person.budget)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingFound}</dt><dd className="break-words">{shown(person.referralSource)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingVisit}</dt><dd className="break-words">{shown(person.visitType)}</dd></div>
              <div className="sm:col-span-2"><dt className="text-xs text-slate-500">{t.bookingPrevious}</dt><dd className="break-words">{shown(person.previousTreatments)}</dd></div>
            </dl>
          </div>
        </div>
      )}
      <h2 className="mt-6 text-lg">{t.platformOverview}</h2>
      <ul className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
        {platforms.map((row: any) => (
          <li key={row.id} className="min-w-0 break-words rounded-xl border border-slate-800 bg-[#101624] p-3">
            <div className="text-sm text-slate-300">{platformLabel[row.id] || row.id}</div>
            <div className="text-lg">{row.value}</div>
            <div className="text-xs text-slate-500">{row.metric === "messages" ? t.metricMessages : row.metric === "posts" ? t.posts : row.metric}</div>
            {!row.connected && <p className="mt-1 text-xs text-slate-400">{t.notConnected}</p>}
          </li>
        ))}
      </ul>
      <h2 className="mt-6 text-lg">{t.activity}</h2>
      {sessions.length === 0 && <p className="mt-2 text-sm text-slate-500">{t.noConversations}</p>}
      {sessions.length > 0 && selected && (
        <div className="mt-2 grid min-h-[32rem] grid-cols-1 gap-3 lg:grid-cols-[18rem_minmax(0,1fr)]">
          <div className="max-h-[40rem] overflow-y-auto rounded-xl border border-slate-800 bg-[#101624] p-3">
            <div className="text-sm text-slate-300">{t.recentSessions}</div>
            <div className="mt-2 space-y-2">
              {sessions.map((row) => (
                <button
                  key={row.key}
                  type="button"
                  className={`w-full rounded-xl border px-3 py-2 text-left ${selected.key === row.key ? `border-orange-500 bg-slate-950 ${hoverActive}` : `border-slate-800 bg-slate-950/40 ${hoverSlate}`}`}
                  onClick={() => {
                    if (row.key !== selected.key) {
                      setReplyText("");
                      setThreadError("");
                    }
                    setSessionKey(row.key);
                  }}
                >
                  <div className="font-medium text-slate-100">{shown(row.name)}</div>
                  <div className="mt-1 text-xs text-slate-400">WhatsApp · {sessionStatus(row, t)} · {activityTime(row.time)}</div>
                </button>
              ))}
            </div>
          </div>
          <div className="flex max-h-[40rem] min-h-[24rem] flex-col overflow-hidden rounded-xl border border-slate-800 bg-[#0c1220]">
            <div className="min-h-0 flex-1 overflow-y-auto p-4">
              <CapturedFacts session={selected} t={t} />
              <div className="mt-4 space-y-3">
                {selected.messages.flatMap((row: any, index: number) => conversationBubbles(row).map((bubble, bubbleIndex) => (
                  <div key={index + "-" + bubbleIndex} className={bubble.side === "user" ? "flex justify-end" : "flex justify-start"}>
                    <div className={bubble.side === "user" ? "max-w-[80%] rounded-2xl bg-orange-500 px-3 py-2 text-sm text-white" : "max-w-[80%] rounded-2xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-slate-100"}>
                      {bubble.cacheHit && <div className="mb-1 text-[10px] font-medium uppercase tracking-wide text-emerald-300">{t.cacheHit}</div>}
                      <div className="whitespace-pre-wrap">{bubble.text}</div>
                      {bubble.side !== "user" && bubble.tokens > 0 && <div className="mt-1 text-[10px] text-slate-500">{bubble.tokens} tok</div>}
                    </div>
                  </div>
                )))}
              </div>
            </div>
            <div className="shrink-0 border-t border-slate-800 p-3">
              {threadError && <p className="mb-2 text-sm text-red-300">{threadError}</p>}
              {threadBusy !== "" && (
                <div className="mb-2 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
                  <span className="h-4 w-4 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
                  <span>{threadStatus}<SavingDots /></span>
                </div>
              )}
              {selected.handover ? (
                <div className="space-y-2">
                  <form className="flex gap-2" onSubmit={sendStaffReply}>
                    <input
                      className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100 disabled:opacity-70"
                      placeholder={t.conversationReply}
                      value={replyText}
                      disabled={threadBusy !== ""}
                      onChange={(e) => setReplyText(e.target.value)}
                    />
                    <button
                      type="submit"
                      className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald}
                      disabled={threadBusy !== "" || replyText.trim() === ""}
                    >
                      {threadBusy === "reply" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                      {threadBusy === "reply" ? t.conversationReplying : t.conversationSend}
                      {threadBusy === "reply" && <SavingDots />}
                    </button>
                  </form>
                  <button
                    type="button"
                    className={"inline-flex items-center gap-2 rounded bg-slate-800 px-3 py-2 text-sm text-slate-100 disabled:opacity-70 " + hoverSlate}
                    disabled={threadBusy !== ""}
                    onClick={handBackToBot}
                  >
                    {threadBusy === "handback" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                    {t.conversationHandBack}
                    {threadBusy === "handback" && <SavingDots />}
                  </button>
                </div>
              ) : (
                <button
                  type="button"
                  className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald}
                  disabled={threadBusy !== ""}
                  onClick={handToPerson}
                >
                  {threadBusy === "handover" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                  {t.conversationHandOver}
                  {threadBusy === "handover" && <SavingDots />}
                </button>
              )}
            </div>
          </div>
        </div>
      )}
    </section>
  );
}

function funnelCopyKey(step: string) {
  if (!step) return "";
  return "funnel" + step.charAt(0) + step.slice(1).toLowerCase();
}

const platformLabel: Record<string, string> = {
  whatsapp: "WhatsApp",
  "whatsapp-status": "WhatsApp Status",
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
  const [locale, setLocale] = useState(lang === "ms" ? "ms" : lang === "zh" ? "zh" : "en");
  const [posts, setPosts] = useState<any[]>([]);
  const [platforms, setPlatforms] = useState<any[]>(fallbackPlatforms);
  const [replyText, setReplyText] = useState("");
  const [reply, setReply] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const scheduleInitial = useRef({
    platform: "FACEBOOK",
    scheduledAt: "",
    mediaUrl: "",
    locale: lang === "ms" ? "ms" : lang === "zh" ? "zh" : "en",
    campaign: "",
    caption: ""
  });
  const scheduleDirty = fieldKey([platform, scheduledAt, mediaUrl, locale, campaign, caption]) !== fieldKey([
    scheduleInitial.current.platform,
    scheduleInitial.current.scheduledAt,
    scheduleInitial.current.mediaUrl,
    scheduleInitial.current.locale,
    scheduleInitial.current.campaign,
    scheduleInitial.current.caption
  ]);
  const replyDirty = replyText.trim() !== "";
  const days = lang === "ms"
    ? ["Isn", "Sel", "Rab", "Kha", "Jum", "Sab", "Ahd"]
    : lang === "zh"
      ? ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
      : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

  async function load() {
    const body = await api("/api/social/" + company);
    setPosts(body.posts || []);
    if (body.platforms && body.platforms.some((row: any) => row.code)) setPlatforms(body.platforms);
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, [company]);

  async function schedule(event: FormEvent) {
    event.preventDefault();
    if (!scheduleDirty) return;
    setError("");
    if (platform === "INSTAGRAM" && !mediaUrl.trim()) {
      setError(t.igMedia);
      return;
    }
    if (!action.start("schedule")) return;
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
      const initial = scheduleInitial.current;
      setPlatform(initial.platform);
      setScheduledAt(initial.scheduledAt);
      setMediaUrl(initial.mediaUrl);
      setLocale(initial.locale);
      setCampaign(initial.campaign);
      setCaption(initial.caption);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Schedule failed");
    } finally {
      action.finish();
    }
  }

  async function sendOneReply(event: FormEvent) {
    event.preventDefault();
    if (!replyDirty) return;
    if (!action.start("reply")) return;
    setError("");
    try {
      const body = await api("/api/social/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, platform, text: replyText })
      });
      setReply(body.answer || "");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Reply failed");
    } finally {
      action.finish();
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
            <option value="zh">ZH</option>
          </select>
          <input className="w-full rounded bg-slate-900 p-2" placeholder={t.campaign} value={campaign} onChange={(e) => setCampaign(e.target.value)} />
          <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.caption} value={caption} onChange={(e) => setCaption(e.target.value)} />
          <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!scheduleDirty || action.busy !== ""}>
            {action.busy === "schedule" && <BusySpinner onDark />}
            {action.busy === "schedule" ? t.actionWorking : t.schedule}
            {action.busy === "schedule" && <SavingDots />}
          </button>
          {action.busy === "schedule" && <BusyLine label={t.actionWorking} />}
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
                  <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setNote((platformLabel[row.id] || row.id) + " — " + t.notConnected)}>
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
      <form className="mt-4 max-w-xl space-y-2" onSubmit={sendOneReply}>
        <p className="text-sm text-slate-400">{t.oneReply}</p>
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder="Comment or DM" value={replyText} onChange={(e) => setReplyText(e.target.value)} />
        <button className={"inline-flex items-center gap-2 rounded bg-slate-700 px-4 py-2 disabled:opacity-70 " + hoverSlateMid} type="submit" disabled={!replyDirty || action.busy !== ""}>
          {action.busy === "reply" && <BusySpinner onDark />}
          {action.busy === "reply" ? t.actionWorking : t.send}
          {action.busy === "reply" && <SavingDots />}
        </button>
        {action.busy === "reply" && <BusyLine label={t.actionWorking} />}
        {reply && <p className="rounded bg-slate-900 p-3">{reply}</p>}
      </form>
    </section>
  );
}

const BOT_PERSONALITIES: { id: string; title: string; detail: string }[] = [
  { id: "gentle", title: "Gentle & Empathetic", detail: "Warm, patient, soft-spoken. Healthcare, wellness, counseling." },
  { id: "professional", title: "Professional & Direct", detail: "Clear, concise. B2B, legal, finance, consulting." },
  { id: "playful", title: "Playful & Friendly", detail: "Chatty, fun, emojis. F&B, lifestyle, fashion, youth." },
  { id: "confident", title: "Confident & Cocky", detail: "Bold, assertive. Luxury, performance, lifestyle premium." },
  { id: "calm", title: "Calm & Trustworthy", detail: "Measured, reassuring. Insurance, medical, financial." },
  { id: "chatty", title: "Chatty & Warm", detail: "Hospitality-first. Hotels, restaurants, aesthetics." },
  { id: "expert", title: "Expert & Technical", detail: "Deep product knowledge, precise. Engineering, automotive, specialty equipment." }
];

const BOT_LANGUAGES = [
  { id: "en", label: "English" },
  { id: "ms", label: "Bahasa Malaysia" },
  { id: "zh", label: "Mandarin" },
  { id: "yue", label: "Cantonese" }
];

function Child({ company, t }: { company: string; t: Record<string, string> }) {
  const [child, setChild] = useState<any>(null);
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [callNote, setCallNote] = useState("");
  const [error, setError] = useState("");
  const [personaSnap, setPersonaSnap] = useState("");
  const [agents, setAgents] = useState<any[]>([]);
  const [providers, setProviders] = useState<{ id: string; label: string }[]>([{ id: "azure-openai", label: "Azure OpenAI (platform)" }]);
  const [botName, setBotName] = useState("");
  const [botIndustry, setBotIndustry] = useState("");
  const [botLanguage, setBotLanguage] = useState("en");
  const [botProvider, setBotProvider] = useState("azure-openai");
  const [botGreeting, setBotGreeting] = useState("");
  const [botPersonality, setBotPersonality] = useState("gentle");
  const [botContext, setBotContext] = useState("");
  const [botNote, setBotNote] = useState("");
  const action = useActionLock();
  const personaDirty = !!child && personaKey(child) !== personaSnap;
  const questionDirty = question.trim() !== "";
  const botDirty = botName.trim() !== "";

  useEffect(() => {
    api("/api/child/" + company).then((body) => {
      setChild(body);
      setPersonaSnap(personaKey(body));
    }).catch((err) => setError(String(err.message || err)));
  }, [company]);

  useEffect(() => {
    api("/api/child/" + company + "/agents").then((body) => setAgents(body.agents || [])).catch(() => setAgents([]));
    api("/api/engines/" + company).then((body) => {
      const connected = (body.engines || []).filter((engine: any) => engine.group === "llm" && engine.connected);
      const azure = body.provider === "AZURE";
      const options: { id: string; label: string }[] = [{ id: "azure-openai", label: "Azure OpenAI (platform)" }];
      connected.forEach((engine: any) => {
        if (engine.id === "openai" && azure) return;
        if (options.some((option) => option.id === engine.id)) return;
        options.push({ id: String(engine.id), label: String(engine.name || engine.id) });
      });
      setProviders(options);
      setBotProvider((current) => options.some((option) => option.id === current) ? current : options[0].id);
    }).catch(() => setProviders([{ id: "azure-openai", label: "Azure OpenAI (platform)" }]));
  }, [company]);

  if (!child) return error ? <p className="text-red-300">{error}</p> : <p>Loading…</p>;

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!personaDirty) return;
    if (!action.start("save")) return;
    setError("");
    try {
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
    setPersonaSnap(personaKey(saved));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  const skills = [
    ["qualify", "qualify"],
    ["book", "book"],
    ["followUp", "followUp"],
    ["handoff", "handoff"]
  ] as const;

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-2xl font-semibold">{t.child}</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.noVoiceKey}</p>
        {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      </div>
      <form
        className="space-y-4 rounded-xl border border-slate-800 bg-[#0c1222] p-4"
        onSubmit={async (event) => {
          event.preventDefault();
          if (!botDirty) return;
          if (!action.start("create-bot")) return;
          setError("");
          setBotNote("");
          try {
            const saved = await api("/api/child/" + company + "/agents", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                name: botName.trim(),
                industry: botIndustry.trim(),
                language: botLanguage,
                llmProvider: botProvider,
                greeting: botGreeting.trim(),
                personality: botPersonality,
                context: botContext.trim()
              })
            });
            setAgents(saved.agents || []);
            const next = await api("/api/child/" + company);
            setChild(next);
            setPersonaSnap(personaKey(next));
            setBotName("");
            setBotIndustry("");
            setBotGreeting("");
            setBotContext("");
            setBotPersonality("gentle");
            setBotLanguage("en");
            setBotNote(saved.agent && saved.agent.name ? String(saved.agent.name) : "");
          } catch (err) {
            setError(err instanceof Error ? err.message : String(err));
          } finally {
            action.finish();
          }
        }}
      >
        <h2 className="text-lg font-medium">Create chatbot</h2>
        <div className="grid gap-3 md:grid-cols-2">
          <label className="block text-sm text-slate-300">Bot name
            <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" placeholder="Shown to customers" value={botName} onChange={(e) => setBotName(e.target.value)} />
          </label>
          <label className="block text-sm text-slate-300">Industry
            <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botIndustry} onChange={(e) => setBotIndustry(e.target.value)} />
          </label>
          <label className="block text-sm text-slate-300">Primary language
            <select className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botLanguage} onChange={(e) => setBotLanguage(e.target.value)}>
              {BOT_LANGUAGES.map((item) => <option key={item.id} value={item.id}>{item.label}</option>)}
            </select>
          </label>
          <label className="block text-sm text-slate-300">LLM provider
            <select className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botProvider} onChange={(e) => setBotProvider(e.target.value)}>
              {providers.map((item) => <option key={item.id} value={item.id}>{item.label}</option>)}
            </select>
          </label>
        </div>
        <label className="block text-sm text-slate-300">Greeting message
          <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" placeholder="Blank means the default greeting" value={botGreeting} onChange={(e) => setBotGreeting(e.target.value)} />
        </label>
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium text-slate-100">Personality</legend>
          {BOT_PERSONALITIES.map((item) => (
            <label key={item.id} className="flex items-start gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-sm">
              <input className="mt-1" type="radio" name="bot-personality" checked={botPersonality === item.id} onChange={() => setBotPersonality(item.id)} />
              <span><span className="font-medium text-slate-100">{item.title}</span><span className="block text-slate-400">{item.detail}</span></span>
            </label>
          ))}
        </fieldset>
        <label className="block text-sm text-slate-300">Extra business context
          <textarea className="mt-1 h-24 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botContext} onChange={(e) => setBotContext(e.target.value)} />
        </label>
        <p className="text-xs text-slate-400">Optional. Facts also go in Knowledge after you create the chatbot.</p>
        <div className="flex flex-wrap gap-2">
          <button
            className={"rounded-lg border border-slate-700 bg-[#101828] px-4 py-2 " + hoverSlate}
            type="button"
            onClick={() => {
              setBotName("");
              setBotIndustry("");
              setBotGreeting("");
              setBotContext("");
              setBotPersonality("gentle");
              setBotLanguage("en");
              setBotProvider(providers[0] ? providers[0].id : "azure-openai");
              setBotNote("");
            }}
          >
            Cancel
          </button>
          <button className={"inline-flex items-center gap-2 rounded-lg bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!botDirty || action.busy !== ""}>
            {action.busy === "create-bot" && <BusySpinner onDark />}
            {action.busy === "create-bot" ? t.knowledgeSaving : "Create chatbot"}
            {action.busy === "create-bot" && <SavingDots />}
          </button>
        </div>
        {action.busy === "create-bot" && <BusyLine label={t.knowledgeSaving} />}
        {botNote && <p className="text-sm text-teal-200">Created {botNote}.</p>}
        {agents.length > 0 && (
          <ul className="space-y-2 text-sm">
            {agents.map((agent) => (
              <li key={agent.id} className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-2">
                <div className="font-medium text-slate-100">{agent.name}</div>
                <div className="text-slate-400">{agent.personalityLabel || agent.personality} · {agent.language} · {agent.llmProvider}{agent.industry ? " · " + agent.industry : ""}</div>
              </li>
            ))}
          </ul>
        )}
      </form>
      <div className="grid items-start gap-4 lg:grid-cols-2">
        <form onSubmit={save} className="space-y-3 rounded-xl border border-slate-800 bg-[#0c1222] p-4">
          <label className="block text-sm text-slate-300">{t.persona}</label>
          <textarea className="h-28 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={child.persona || ""} onChange={(e) => setChild({ ...child, persona: e.target.value })} />
          <h2 className="text-sm font-medium text-slate-100">{t.skills}</h2>
          <div className="grid gap-2 sm:grid-cols-2">
            {skills.map(([key, label]) => (
              <label key={key} className="flex items-center gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-sm">
                <input type="checkbox" checked={!!child[key]} onChange={(e) => setChild({ ...child, [key]: e.target.checked })} />
                {label}
              </label>
            ))}
          </div>
          <h2 className="text-sm font-medium text-slate-100">{t.spoken}</h2>
          {([
            ["voiceCold", t.voiceCold],
            ["voicePostTreatment", t.voicePost],
            ["voiceWinBack", t.voiceWin]
          ] as const).map(([key, label]) => (
            <label key={key} className="flex items-center gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-sm">
              <input type="checkbox" checked={!!child[key]} onChange={(e) => setChild({ ...child, [key]: e.target.checked })} />
              {label}
            </label>
          ))}
          <div className="flex flex-wrap gap-2">
            <button className={"inline-flex items-center gap-2 rounded-lg bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!personaDirty || action.busy !== ""}>
              {action.busy === "save" && <BusySpinner onDark />}
              {action.busy === "save" ? t.knowledgeSaving : t.save}
              {action.busy === "save" && <SavingDots />}
            </button>
            <button
              className={"inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2 disabled:opacity-70 " + hoverSlate}
              type="button"
              disabled={action.busy !== ""}
              onClick={async () => {
                if (!action.start("call")) return;
                setError("");
                try {
                  const body = await api("/api/voice/" + company + "/call", { method: "POST" });
                  setCallNote(body.sent ? "" : t.noVoiceKey);
                } catch (err) {
                  setError(err instanceof Error ? err.message : String(err));
                } finally {
                  action.finish();
                }
              }}
            >
              {action.busy === "call" && <BusySpinner onDark />}
              {action.busy === "call" ? t.actionWorking : t.placeCall}
              {action.busy === "call" && <SavingDots />}
            </button>
          </div>
          {(action.busy === "save" || action.busy === "call") && <BusyLine label={action.busy === "save" ? t.knowledgeSaving : t.actionWorking} />}
          {callNote && <p className="text-sm text-amber-200">{callNote}</p>}
        </form>
        <form
          className="space-y-3 rounded-xl border border-slate-800 bg-[#0c1222] p-4"
          onSubmit={async (event) => {
            event.preventDefault();
            if (!questionDirty) return;
            if (!action.start("ask")) return;
            setError("");
            try {
              const body = await api("/api/ask", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ tenantCode: company, waUser: "60110001111", question })
              });
              setAnswer((body.emotion ? "[" + body.emotion + "] " : "") + (body.answer || ""));
            } catch (err) {
              setError(err instanceof Error ? err.message : String(err));
            } finally {
              action.finish();
            }
          }}
        >
          <h2 className="text-base font-medium text-white">{t.ask}</h2>
          <textarea className="h-28 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" placeholder={t.question} value={question} onChange={(e) => setQuestion(e.target.value)} />
          <button className={"inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2 text-sm disabled:opacity-70 " + hoverSlate} type="submit" disabled={!questionDirty || action.busy !== ""}>
            {action.busy === "ask" && <BusySpinner onDark />}
            {action.busy === "ask" ? t.actionWorking : t.send}
            {action.busy === "ask" && <SavingDots />}
          </button>
          {action.busy === "ask" && <BusyLine label={t.actionWorking} />}
          {answer && <p className="rounded-lg border border-slate-800 bg-[#101828] p-3 text-sm">{answer}</p>}
          <label className="block text-sm text-slate-300">{t.upload}</label>
          <input
            type="file"
            accept=".txt"
            disabled={action.busy !== ""}
            onChange={async (event) => {
              const file = event.target.files?.[0];
              if (!file || !action.start("file")) return;
              setError("");
              try {
                const form = new FormData();
                form.set("tenantCode", company);
                form.set("title", file.name);
                form.set("file", file);
                await api("/api/ingest/file", { method: "POST", body: form });
              } catch (err) {
                setError(err instanceof Error ? err.message : String(err));
              } finally {
                action.finish();
              }
            }}
          />
          {action.busy === "file" && <BusyLine label={t.knowledgeSaving} />}
        </form>
      </div>
    </section>
  );
}

type RevenueGrain = "week" | "month" | "quarter";
type RevenuePoint = { label: string; amount: number };
type StoredReport = { id: string; title: string; detail: string; fileUrl: string | null };
type SeoKeyword = { query: string; position: number | null; change: number | null; volume: number | null };

function finiteNumber(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "") {
    const parsed = Number(value);
    if (Number.isFinite(parsed)) return parsed;
  }
  return null;
}

function readChange(data: any, key: string): number | null {
  const changeKey = key + "Change";
  if (data && Object.prototype.hasOwnProperty.call(data, changeKey)) {
    const direct = finiteNumber(data[changeKey]);
    if (direct != null) return direct;
  }
  const changes = data?.changes;
  if (changes && typeof changes === "object" && Object.prototype.hasOwnProperty.call(changes, key)) {
    return finiteNumber(changes[key]);
  }
  return null;
}

function formatChange(value: number): string {
  if (value > 0) return "+" + value + "%";
  return value + "%";
}

function readRevenuePoints(data: any, grain: RevenueGrain): RevenuePoint[] | null {
  const keys: Record<RevenueGrain, string[]> = {
    week: ["revenueByWeek", "weeklyRevenue"],
    month: ["revenueByMonth", "monthlyRevenue"],
    quarter: ["revenueByQuarter", "quarterlyRevenue"]
  };
  for (const key of keys[grain]) {
    if (!data || !Object.prototype.hasOwnProperty.call(data, key)) continue;
    const raw = data[key];
    const points: RevenuePoint[] = [];
    const add = (label: unknown, amount: unknown) => {
      const value = finiteNumber(amount);
      if (value == null || typeof label !== "string" || label.trim() === "") return;
      points.push({ label: label.trim(), amount: value });
    };
    if (Array.isArray(raw)) {
      raw.forEach((item) => {
        if (!item || typeof item !== "object") return;
        add(item.label ?? item.month ?? item.period ?? item.week ?? item.quarter, item.amount ?? item.revenue ?? item.value);
      });
    } else if (raw && typeof raw === "object") {
      Object.entries(raw).forEach(([label, amount]) => add(label, amount));
    }
    return points;
  }
  return null;
}

function safeFileUrl(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const url = value.trim();
  if (!url || url.startsWith("//")) return null;
  if (url.startsWith("/")) return url;
  try {
    const parsed = new URL(url);
    if (parsed.protocol === "https:" || parsed.protocol === "http:") return url;
  } catch {
    return null;
  }
  return null;
}

function readReports(data: any): StoredReport[] {
  const raw = data?.reports;
  if (!Array.isArray(raw)) return [];
  return raw.flatMap((row: any, index: number) => {
    if (!row || typeof row !== "object") return [];
    const title = typeof row.title === "string" && row.title.trim()
      ? row.title.trim()
      : typeof row.name === "string" && row.name.trim()
        ? row.name.trim()
        : "";
    const detail = ["cadence", "period", "range", "generatedAt", "createdAt"]
      .map((key) => row[key])
      .filter((part) => typeof part === "string" && part.trim() !== "")
      .join(" · ");
    const fileUrl = safeFileUrl(row.fileUrl) || safeFileUrl(row.downloadUrl) || safeFileUrl(row.pdfUrl) || safeFileUrl(row.file);
    const id = row.id == null ? "report-" + index : String(row.id);
    return [{ id, title, detail, fileUrl }];
  });
}

function readSeo(data: any): { connected: boolean; rows: SeoKeyword[] } {
  const consoleBox = data?.googleSearchConsole;
  const connected = data?.searchConsoleConnected === true || consoleBox?.connected === true;
  if (!connected) return { connected: false, rows: [] };
  const raw = Array.isArray(data?.keywords)
    ? data.keywords
    : Array.isArray(data?.seoKeywords)
      ? data.seoKeywords
      : Array.isArray(consoleBox?.keywords)
        ? consoleBox.keywords
        : [];
  const rows = raw.flatMap((row: any) => {
    const query = typeof row?.query === "string" ? row.query.trim() : typeof row?.keyword === "string" ? row.keyword.trim() : "";
    if (!query) return [];
    return [{
      query,
      position: finiteNumber(row.position ?? row.rank),
      change: finiteNumber(row.change ?? row.changePercent),
      volume: finiteNumber(row.volume ?? row.impressions)
    }];
  });
  return { connected: true, rows };
}

function AnalyticsMetric({ label, value, change }: { label: string; value: number; change: number | null }) {
  return (
    <div className="min-w-0 rounded-2xl border border-slate-800 bg-[#101624] px-4 py-4">
      <div className="break-words text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
      <div className="mt-3 text-3xl font-semibold tabular-nums tracking-tight text-white">{value.toLocaleString()}</div>
      {change != null && (
        <div className={`mt-2 text-sm font-medium ${change < 0 ? "text-rose-400" : "text-emerald-400"}`}>{formatChange(change)}</div>
      )}
    </div>
  );
}

function RevenueChart({ points, emptyLabel }: { points: RevenuePoint[] | null; emptyLabel: string }) {
  const series = points != null && points.length > 0 ? points : [];
  const max = series.length > 0 ? Math.max(...series.map((point) => point.amount)) : 0;
  return (
    <div className="mt-5">
      <div className="relative h-56">
        <div className="absolute inset-x-0 top-1 border-t border-slate-800" />
        <div className="absolute inset-x-0 top-1/3 border-t border-slate-800" />
        <div className="absolute inset-x-0 top-2/3 border-t border-slate-800" />
        <div className="absolute inset-x-8 bottom-0 border-t border-slate-500" />
        <span className="absolute bottom-1 left-0 text-[10px] leading-none text-slate-500">0</span>
        {series.length > 0 ? (
          <div className="absolute inset-x-8 bottom-0 top-0 flex items-end gap-2">
            {series.map((point, index) => {
              const height = max > 0 ? (point.amount / max) * 100 : 0;
              return (
                <div key={point.label + index} className="flex h-full min-w-0 flex-1 flex-col justify-end">
                  <div className="mb-1 truncate text-center text-[10px] text-teal-100">{point.amount.toLocaleString()}</div>
                  <div className="flex h-[calc(100%-1.25rem)] items-end">
                    <div
                      className="mx-auto w-full max-w-12 rounded-t-md bg-gradient-to-t from-teal-600 to-teal-300"
                      style={{ height: height + "%" }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          <p className="absolute inset-0 flex items-center justify-center px-8 text-center text-sm text-slate-500">{emptyLabel}</p>
        )}
      </div>
      {series.length > 0 && (
        <div className="mt-2 flex gap-2 pl-8">
          {series.map((point, index) => (
            <div key={point.label + index} className="min-w-0 flex-1 truncate text-center text-[10px] text-slate-500">{point.label}</div>
          ))}
        </div>
      )}
    </div>
  );
}

function Analytics({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [grain, setGrain] = useState<RevenueGrain>("month");
  useEffect(() => {
    api("/api/analytics/" + company).then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);
  if (error) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const impressions = finiteNumber(data.impressions) ?? 0;
  const clicks = finiteNumber(data.clicks) ?? 0;
  const conversions = finiteNumber(data.conversionNumerator) ?? finiteNumber(data.funnel?.counts?.CONVERTED) ?? 0;
  const revenue = data.revenueStored === true ? (finiteNumber(data.revenue) ?? 0) : 0;
  const savings = finiteNumber(data.aiCostSavings) ?? finiteNumber(data.costSavings) ?? finiteNumber(data.savings) ?? 0;
  const points = readRevenuePoints(data, grain);
  const reports = readReports(data);
  const seo = readSeo(data);
  const grains: { id: RevenueGrain; label: string }[] = [
    { id: "week", label: t.analyticsWeekly },
    { id: "month", label: t.analyticsMonthly },
    { id: "quarter", label: t.analyticsQuarterly }
  ];

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-2xl font-semibold text-white">{t.analytics}</h1>
        <p className="mt-1 text-sm text-slate-400">{t.analyticsSubtitle}</p>
      </div>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-5">
        <AnalyticsMetric label={t.analyticsImpressions} value={impressions} change={readChange(data, "impressions")} />
        <AnalyticsMetric label={t.analyticsClicks} value={clicks} change={readChange(data, "clicks")} />
        <AnalyticsMetric label={t.analyticsConversions} value={conversions} change={readChange(data, "conversions")} />
        <AnalyticsMetric label={t.analyticsRevenue} value={revenue} change={readChange(data, "revenue")} />
        <AnalyticsMetric label={t.analyticsSavings} value={savings} change={readChange(data, "savings")} />
      </div>
      {impressions === 0 && clicks === 0 && <p className="text-sm text-slate-500">{t.analyticsAdNote}</p>}
      <div className="rounded-2xl border border-slate-800 bg-[#101624] p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-base font-medium text-white">{t.analyticsTrend}</h2>
          <div className="flex rounded-lg bg-[#0b1020] p-1 text-xs" role="group" aria-label={t.analyticsTrend}>
            {grains.map((item) => (
              <button
                key={item.id}
                type="button"
                aria-pressed={grain === item.id}
                className={`rounded-md px-3 py-1 ${grain === item.id ? `bg-teal-500 font-medium text-slate-950 ${hoverActive}` : `text-slate-400 ${hoverSlate}`}`}
                onClick={() => setGrain(item.id)}
              >
                {item.label}
              </button>
            ))}
          </div>
        </div>
        <RevenueChart points={points} emptyLabel={t.analyticsNoRevenue} />
      </div>
      <div className="grid gap-3 lg:grid-cols-2">
        <div className="rounded-2xl border border-slate-800 bg-[#101624] p-4">
          <h2 className="text-base font-medium text-white">{t.analyticsReports}</h2>
          {reports.length === 0 ? (
            <p className="mt-4 rounded-xl bg-[#0b1020] px-4 py-6 text-sm text-slate-500">{t.analyticsNoReports}</p>
          ) : (
            <ul className="mt-4 space-y-2">
              {reports.map((row) => (
                <li key={row.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3">
                  <div className="min-w-0">
                    <div className="break-words text-sm font-medium text-slate-100">{row.title || t.analyticsReport}</div>
                    {row.detail && <div className="mt-1 break-words text-xs text-slate-500">{row.detail}</div>}
                  </div>
                  {row.fileUrl && (
                    <a
                      href={row.fileUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="shrink-0 rounded-lg border border-teal-500 px-3 py-1.5 text-xs font-medium text-teal-300"
                    >
                      {t.analyticsDownload}
                    </a>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>
        <div className="rounded-2xl border border-slate-800 bg-[#101624] p-4">
          <h2 className="text-base font-medium text-white">{t.analyticsSeo}</h2>
          {seo.connected && seo.rows.length > 0 ? (
            <ul className="mt-4 space-y-2">
              {seo.rows.map((row) => (
                <li key={row.query} className="flex items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3">
                  <span className="min-w-0 break-words text-sm text-slate-200">{row.query}</span>
                  <span className="shrink-0 text-sm tabular-nums text-slate-300">
                    {row.position != null ? "#" + row.position : ""}
                    {row.change != null ? " " + formatChange(row.change) : ""}
                    {row.volume != null ? " " + row.volume.toLocaleString() : ""}
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <div className="mt-4 rounded-xl bg-[#0b1020] px-4 py-4">
              <div className="flex items-center justify-between gap-3">
                <span className="text-sm text-slate-300">{t.analyticsSeoKeywords}</span>
                <span className="text-xl font-semibold tabular-nums text-white">0</span>
              </div>
              {!seo.connected && <p className="mt-2 text-sm text-slate-500">{t.analyticsSeoOff}</p>}
            </div>
          )}
        </div>
      </div>
    </section>
  );
}

function Billing({ company, t }: { company: string; t: Record<string, string> }) {
  const [status, setStatus] = useState<any>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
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
            className={"rounded border border-slate-700 bg-slate-900 p-4 text-left disabled:opacity-70 " + hoverSlate}
            disabled={action.busy !== ""}
            onClick={async () => {
              if (!action.start(plan.id)) return;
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
              } finally {
                action.finish();
              }
            }}
          >
            <div className="text-lg">{plan.id}</div>
            <div className="text-teal-300">{plan.price}/mo</div>
            {action.busy === plan.id && (
              <div className="mt-2 inline-flex items-center gap-2 text-sm text-teal-100">
                <BusySpinner onDark />
                {t.actionWorking}
                <SavingDots />
              </div>
            )}
          </button>
        ))}
      </div>
      {action.busy !== "" && <BusyLine label={t.actionWorking} />}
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
  const action = useActionLock();

  useEffect(() => {
    api("/api/engines/" + company).then(setData).catch((err) => setError(String(err.message || err)));
    api("/api/video/" + company).then((body) => setJobs(body.jobs || [])).catch(() => setJobs([]));
  }, [company]);

  async function assign(role: string, engineId: string) {
    if (!action.start("assign:" + role + ":" + engineId)) return;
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
    } finally {
      action.finish();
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
                <div className="mt-2 flex items-center gap-2 text-emerald-300">
                  {role.group === "llm" && role.engineId ? <LlmMark id={role.engineId} name={role.engineName} /> : null}
                  <span>{role.engineName || "None connected"}</span>
                </div>
                <p className="mt-1 text-xs text-slate-400">{role.blurb}</p>
                <button className="mt-3 rounded px-1.5 py-0.5 text-xs text-emerald-400 transition-colors hover:bg-teal-900/60 hover:text-teal-200" type="button" onClick={() => setPicking(picking === role.id ? "" : role.id)}>
                  Change engine
                </button>
                {picking === role.id && (
                  <div className="mt-2 space-y-1">
                    {choices.length === 0 && <p className="text-xs text-slate-500">No connected engine for this layer.</p>}
                    {choices.map((engine: any) => (
                      <button key={engine.id} type="button" className={"flex w-full items-center gap-2 rounded bg-slate-900 px-2 py-1 text-left text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => assign(role.id, engine.id)}>
                        {action.busy === "assign:" + role.id + ":" + engine.id ? (
                          <>
                            <BusySpinner onDark />
                            <span>{t.actionWorking}</span>
                            <SavingDots />
                          </>
                        ) : (
                          <>
                            {engine.group === "llm" ? <LlmMark id={engine.id} name={engine.name} /> : null}
                            <span>{engine.name}</span>
                          </>
                        )}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
        {action.busy.indexOf("assign:") === 0 && <BusyLine label={t.actionWorking} />}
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
          if (videoTitle.trim() === "" && videoPrompt.trim() === "") return;
          if (!action.start("video")) return;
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
          } finally {
            action.finish();
          }
        }}
      >
        <h2 className="text-lg">{t.videoJobs}</h2>
        <p className="text-sm text-slate-400">{t.videoNote}</p>
        <input className="w-full rounded bg-slate-900 p-2" placeholder={t.videoTitle} value={videoTitle} onChange={(e) => setVideoTitle(e.target.value)} />
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.videoPrompt} value={videoPrompt} onChange={(e) => setVideoPrompt(e.target.value)} />
        <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={(videoTitle.trim() === "" && videoPrompt.trim() === "") || action.busy !== ""}>
          {action.busy === "video" && <BusySpinner onDark />}
          {action.busy === "video" ? t.knowledgeSaving : t.createVideo}
          {action.busy === "video" && <SavingDots />}
        </button>
        {action.busy === "video" && <BusyLine label={t.knowledgeSaving} />}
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

function llmMarkKind(id?: string, name?: string) {
  const key = `${id || ""}`.trim().toLowerCase();
  if (key === "openai" || key === "chatgpt") return "openai";
  if (key === "claude") return "claude";
  if (key === "gemini") return "gemini";
  if (key === "deepseek") return "deepseek";
  if (key === "qwen") return "qwen";
  if (key === "llama") return "llama";
  const label = `${name || ""}`.toLowerCase();
  if (label.includes("chatgpt") || label.includes("gpt-4") || label.includes("openai")) return "openai";
  if (label.includes("claude")) return "claude";
  if (label.includes("gemini")) return "gemini";
  if (label.includes("deepseek")) return "deepseek";
  if (label.includes("qwen")) return "qwen";
  if (label.includes("llama")) return "llama";
  return "";
}

function LlmMark({ id, name }: { id?: string; name?: string }) {
  const kind = llmMarkKind(id, name);
  if (!kind) return null;
  const box = "h-5 w-5 shrink-0";
  if (kind === "openai") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-slate-100`} aria-hidden="true">
        {[0, 60, 120, 180, 240, 300].map((angle) => (
          <path
            key={angle}
            fill="currentColor"
            transform={`rotate(${angle} 12 12)`}
            d="M12 2.4C13.8 2.8 15.3 4.4 15.1 6.4 14.9 8.2 13.6 9.6 12.4 10.2 12.15 10.35 11.85 10.35 11.6 10.2 10.4 9.6 9.1 8.2 8.9 6.4 8.7 4.4 10.2 2.8 12 2.4Z"
          />
        ))}
      </svg>
    );
  }
  if (kind === "claude") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-orange-300`} aria-hidden="true">
        <path fill="currentColor" d="M12 1.8 13.2 8.2 19.4 4.8 15.6 10.1 22.2 12 15.6 13.9 19.4 19.2 13.2 15.8 12 22.2 10.8 15.8 4.6 19.2 8.4 13.9 1.8 12 8.4 10.1 4.6 4.8 10.8 8.2z" />
      </svg>
    );
  }
  if (kind === "gemini") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-sky-300`} aria-hidden="true">
        <path fill="currentColor" d="M12 2.2c.5 5.8 3 9.4 8.2 9.8-4.8.5-7.8 3-8.2 9.8-.5-5.8-3-9.4-8.2-9.8 4.8-.5 7.8-3 8.2-9.8z" />
      </svg>
    );
  }
  if (kind === "deepseek") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-cyan-300`} aria-hidden="true">
        <path fill="currentColor" d="M4.8 13.1 2.1 10.3C3.4 11.4 4.6 12.1 5.8 12.4 6.6 10.2 8.8 8.8 11.6 8.6 14 8.2 16.2 8.8 17.6 10.2 19.4 10.6 21.2 12 20.6 13.6 20 15.4 17.6 17.2 14.2 17.4 10.6 17.6 7.6 16.4 6.2 14.8L2.1 16.4C3.2 15.2 4.2 14.2 4.8 13.1Z" />
        <path d="M15.2 8.6c.4-1.2 1-2.2 1.5-3M16.8 8.8c.6-1.1 1.5-1.9 2.4-2.6" fill="none" stroke="currentColor" strokeWidth="1.2" strokeLinecap="round" />
        <circle cx="17.4" cy="12.6" r="0.55" fill="#101626" />
      </svg>
    );
  }
  if (kind === "qwen") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-violet-300`} fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
        <circle cx="11.5" cy="11.2" r="5.2" />
        <path d="M15.1 15 18.6 19" />
      </svg>
    );
  }
  return (
    <svg viewBox="0 0 24 24" className={`${box} text-amber-200`} aria-hidden="true">
      <path fill="currentColor" d="M4.6 13.2c.8-.15 1.5.45 1.55 1.15-.7.45-1.6.35-2.15-.25.15-.35.35-.7.6-.9z" />
      <ellipse cx="10" cy="14.6" rx="5.1" ry="2.9" fill="currentColor" />
      <path fill="currentColor" d="M11.8 12.8c.8-3.2 2.4-5.2 3.8-6l1.6 1.8c-1.2 1.6-2 3.8-2.4 6.2z" />
      <ellipse cx="17.1" cy="7.5" rx="3.1" ry="1.85" fill="currentColor" />
      <path fill="currentColor" d="M15.3 6.3 16.2 2.5 18.1 6.2z" />
      <path fill="currentColor" d="M6.5 16.2h2.5V20.6H6.5zM11.3 16.4h2.5v4.2h-2.5z" />
    </svg>
  );
}

function EngineList({ title, engines, onConnect }: { title: string; engines: any[]; onConnect: (note: string) => void }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-950 p-4">
      <h2 className="text-sm text-slate-300">{title}</h2>
      <ul className="mt-3 space-y-2">
        {engines.map((engine) => (
          <li key={engine.id} className="flex items-center justify-between rounded-lg border border-slate-800 bg-[#101626] px-3 py-2 text-sm">
            <div className="flex min-w-0 items-center gap-2">
              {engine.group === "llm" ? <LlmMark id={engine.id} name={engine.name} /> : null}
              <div className="min-w-0">
                <div>{engine.name}</div>
                <div className="text-xs text-slate-500">{engine.vendor}</div>
              </div>
            </div>
            {engine.connected ? (
              <span className="shrink-0 text-xs text-emerald-400">Connected</span>
            ) : (
              <button type="button" className={"shrink-0 rounded bg-slate-800 px-2 py-1 text-xs text-slate-300 " + hoverSlate} onClick={() => onConnect(engine.name + " is not connected. " + engine.note + ".")}>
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

const templateZh: Record<string, string> = {
  beauty: "美容与健康",
  fnb: "餐饮",
  healthcare: "医疗 / 牙科",
  education: "教育 / 补习",
  realestate: "房地产",
  ecommerce: "电商",
  automotive: "汽车",
  professional: "专业服务"
};

const funnelChannelPills = [
  { id: "tiktok", label: "TikTok" },
  { id: "instagram", label: "Instagram" },
  { id: "facebook", label: "Facebook" },
  { id: "xhs", label: "XHS/RedBook" },
  { id: "google-business", label: "Google" },
  { id: "telegram", label: "Telegram" }
];

function metricText(value: unknown) {
  if (typeof value === "number" && Number.isFinite(value)) return String(value);
  if (typeof value === "string" && value.trim() !== "") return value.trim();
  return "0";
}

function FunnelBuilder({ company, t, lang }: { company: string; t: Record<string, string>; lang: Lang }) {
  const [data, setData] = useState<any>(null);
  const [stage, setStage] = useState("TOFU");
  const [prompt, setPrompt] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();

  useEffect(() => {
    api("/api/funnel/" + company + "/builder").then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const selected = (data.stages || []).find((row: any) => row.id === stage) || data.stages?.[0];
  const staff = (data.strategies || []).filter((row: any) => row.stage === stage && row.template === data.template);
  const metrics = [
    { id: "reach", label: t.reach, value: metricText(selected?.reach) },
    { id: "ctr", label: t.ctr, value: metricText(selected?.ctr) },
    { id: "cost", label: t.cost, value: metricText(selected?.cost) }
  ];

  function templateLabel(row: any) {
    if (lang === "ms") return templateBm[row.id] || row.name;
    if (lang === "zh") return templateZh[row.id] || row.name;
    return row.name;
  }

  async function chooseTemplate(template: string) {
    if (!action.start("template:" + template)) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/template", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ template })
      }));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save template");
    } finally {
      action.finish();
    }
  }

  async function generate(event: FormEvent) {
    event.preventDefault();
    const strategyDirty = prompt.trim() !== "";
    if (!strategyDirty) return;
    if (!action.start("generate")) return;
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
    } finally {
      action.finish();
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold tracking-tight">{t.funnel}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.funnelSubtitle}</p>
      <div className="mt-4 flex flex-wrap gap-2">
        {(data.stages || []).map((row: any) => (
          <button
            key={row.id}
            type="button"
            className={`rounded-full border px-3 py-1.5 text-xs sm:text-sm ${stage === row.id ? `border-blue-500 bg-blue-600 text-white ${hoverActive}` : `border-slate-700 bg-[#121a2f] text-slate-300 ${hoverSlate}`}`}
            onClick={() => setStage(row.id)}
          >
            {t[stageKey[row.id]] || row.id}
          </button>
        ))}
      </div>
      <div className="mt-4 grid items-start gap-4 xl:grid-cols-[minmax(0,1.25fr)_minmax(18rem,0.9fr)]">
        <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
          <h2 className="flex items-center gap-2 text-sm font-medium text-slate-100">
            <span className="text-sky-400" aria-hidden="true">✦</span>
            {t.strategies}
          </h2>
          <ul className="mt-3 space-y-2 text-sm">
            {staff.map((row: any, index: number) => {
              const title = String(row.title || "").trim();
              const text = String(row.prompt || "").trim();
              return (
                <li key={stage + "-" + index} className="flex items-start gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2.5">
                  <span className="mt-0.5 text-sky-400" aria-hidden="true">✓</span>
                  <div className="min-w-0">
                    <div className="break-words">{title || text}</div>
                    {text !== "" && text !== title && <div className="mt-1 break-words text-slate-300">{text}</div>}
                    <div className="text-xs text-slate-500">{t.staffSaved}</div>
                  </div>
                </li>
              );
            })}
            {staff.length === 0 && (
              <li className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-3 text-slate-500">
                {(t.noStrategies || "").replace("{stage}", t[stageKey[stage]] || stage)}
              </li>
            )}
          </ul>
          <form onSubmit={generate} className="mt-4 space-y-2">
            <textarea className="w-full rounded-lg border border-slate-800 bg-[#101828] p-2 text-sm" rows={2} placeholder={t.prompt} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
            <button className={"flex w-full items-center justify-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2.5 text-sm text-sky-300 disabled:opacity-70 " + hoverSlate} type="submit" disabled={prompt.trim() === "" || action.busy !== ""}>
              {action.busy === "generate" ? <BusySpinner onDark /> : <span aria-hidden="true">✦</span>}
              {action.busy === "generate" ? t.actionWorking : t.generate}
              {action.busy === "generate" && <SavingDots />}
            </button>
            {action.busy === "generate" && <BusyLine label={t.actionWorking} />}
          </form>
          {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
        </div>
        <div className="space-y-4">
          <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.stageMetrics}</h2>
            <div className="mt-3 grid grid-cols-3 gap-2">
              {metrics.map((metric) => (
                <div key={metric.id} className="rounded-lg border border-slate-800 bg-[#101828] px-2 py-3 text-center">
                  <div className="text-[10px] font-medium uppercase tracking-wider text-slate-500">{metric.label}</div>
                  <div className="mt-1 text-lg font-semibold text-sky-400 sm:text-xl">{metric.value}</div>
                </div>
              ))}
            </div>
            <p className="mt-3 text-xs text-slate-500">{t.noAd}</p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.channels}</h2>
            <div className="mt-3 flex flex-wrap gap-2">
              {funnelChannelPills.map((pill) => {
                const row = (data.channels || []).find((item: any) => item.id === pill.id);
                const live = row?.active === true;
                return (
                  <span
                    key={pill.id}
                    className={`rounded-full border px-3 py-1 text-xs ${live ? "border-sky-500/50 bg-sky-500/10 text-sky-200" : "border-slate-800 bg-[#101828] text-slate-500"}`}
                  >
                    {pill.label}
                  </span>
                );
              })}
            </div>
          </div>
          <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.industryTemplates}</h2>
            <p className="mt-1 text-xs text-slate-500">{t.funnelIntro}</p>
            {!data.loaded && (
              <p className="mt-2 text-sm text-amber-200">{data.templateName}. {t.notLoaded}</p>
            )}
            <div className="mt-3 grid grid-cols-2 gap-2">
              {(data.templates || []).map((row: any) => (
                <button
                  key={row.id}
                  type="button"
                  className={`inline-flex w-full items-center justify-center gap-2 rounded-lg border px-3 py-3 text-center text-sm disabled:opacity-70 ${data.template === row.id ? `border-sky-500/70 bg-sky-500/10 text-white ${hoverActive}` : `border-slate-800 bg-[#101828] text-slate-300 ${hoverSlate}`}`}
                  disabled={action.busy !== ""}
                  onClick={() => chooseTemplate(row.id)}
                >
                  {action.busy === "template:" + row.id && <BusySpinner onDark />}
                  {action.busy === "template:" + row.id ? t.actionWorking : templateLabel(row)}
                  {action.busy === "template:" + row.id && <SavingDots />}
                </button>
              ))}
            </div>
            {action.busy.indexOf("template:") === 0 && <BusyLine label={t.actionWorking} />}
          </div>
        </div>
      </div>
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
  const [tagRows, setTagRows] = useState<any[]>([]);
  const [tagSnap, setTagSnap] = useState("");
  const action = useActionLock();
  const tagDirty = tagKey(tagRows) !== tagSnap;
  const promoDirty = promoForm.title.trim() !== "" && fieldKey([promoForm.title, promoForm.details, promoForm.startsOn, promoForm.endsOn]) !== fieldKey(["", "", "", ""]);
  const replyDirty = reply.trim() !== "";

  async function loadLeads() {
    const data = await api("/api/leads/" + company);
    setLeads(data.leads || []);
  }
  async function loadPromos() {
    const data = await api("/api/promotions/" + company);
    setPromos(data.promotions || []);
  }
  async function loadTags() {
    const data = await api("/api/settings/tags/" + company);
    const tags = data.tags || [];
    setTagRows(tags);
    setTagSnap(tagKey(tags));
  }
  async function loadInbox(waUser: string) {
    const data = await api("/api/inbox/" + company + "?waUser=" + encodeURIComponent(waUser));
    setMessages(data.messages || []);
  }

  useEffect(() => {
    Promise.all([loadLeads(), loadPromos(), loadTags()]).catch((err) => setError(String(err.message || err)));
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
    if (!action.start("reply")) return;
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
    } finally {
      action.finish();
    }
  }

  async function resumeBot() {
    if (!selected) return;
    if (!action.start("resume")) return;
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
    } finally {
      action.finish();
    }
  }

  async function addPromo() {
    if (!promoDirty) return;
    if (!action.start("promo")) return;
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
    } finally {
      action.finish();
    }
  }

  async function deactivatePromo(id: number) {
    if (!action.start("off:" + id)) return;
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
    } finally {
      action.finish();
    }
  }

  function patchTag(index: number, patch: Record<string, unknown>) {
    setTagRows(tagRows.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  async function saveTags() {
    if (!tagDirty) return;
    if (!action.start("tags")) return;
    setError("");
    setNote("");
    try {
      const data = await api("/api/settings/tags/" + company, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          tags: tagRows
            .filter((row) => String(row.label || "").trim())
            .map((row) => ({
              id: row.id || "",
              label: row.label,
              phrases: row.phrases || "",
              explicitOnly: !!row.explicitOnly
            }))
        })
      });
      const tags = data.tags || [];
      setTagRows(tags);
      setTagSnap(tagKey(tags));
      setNote(t.saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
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
                  className={"w-full rounded px-3 py-2 text-left " + (selected?.waUser === lead.waUser ? `bg-slate-800 ${hoverActive}` : `bg-slate-900 ${hoverSlate}`)}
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
                  <button type="button" className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-2 py-1 text-xs font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={action.busy !== ""} onClick={resumeBot}>
                    {action.busy === "resume" && <BusySpinner />}
                    {action.busy === "resume" ? t.actionWorking : t.resumeBot}
                    {action.busy === "resume" && <SavingDots />}
                  </button>
                )}
              </div>
              <StoredAnswers lead={selected} title={t.answers} />
              <div className="mt-3 max-h-72 space-y-2 overflow-y-auto rounded bg-slate-900 p-3 text-sm">
                {messages.map((m) => {
                  const promoMsg = m.question === "[promo]" || m.emotion === "promo";
                  return (
                  <div key={m.id} className="border-b border-slate-800 pb-2 last:border-0">
                    {m.question && m.question !== "[staff]" && !promoMsg && <div className="text-slate-300">Customer: {m.question}</div>}
                    {m.answer && !promoMsg && <div className={m.staff ? "text-teal-300" : "text-slate-400"}>{m.staff ? "Staff" : "Bot"}: {String(m.answer).replace(/^\[staff\]\s*/, "")}</div>}
                    {promoMsg && <div className="whitespace-pre-wrap text-teal-300">{t.promoSent}: {String(m.answer || "")}</div>}
                  </div>
                  );
                })}
              </div>
              <div className="mt-3 flex gap-2">
                <input
                  className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                  placeholder={t.replyPlaceholder}
                  value={reply}
                  onChange={(e) => setReply(e.target.value)}
                  onKeyDown={(e) => { if (e.key === "Enter") sendReply(); }}
                />
                <button type="button" className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!replyDirty || action.busy !== ""} onClick={sendReply}>
                  {action.busy === "reply" && <BusySpinner />}
                  {action.busy === "reply" ? t.actionWorking : t.send}
                  {action.busy === "reply" && <SavingDots />}
                </button>
              </div>
              {(action.busy === "reply" || action.busy === "resume") && <BusyLine label={t.actionWorking} />}
            </>
          )}
        </div>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.crmTagsTitle}</h2>
          <div className="flex gap-2">
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setTagRows(tagRows.concat([{ id: "", label: "", phrases: "", explicitOnly: false, selected: false }]))}>{t.addRow}</button>
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setTagRows(tagRows.filter((row) => !row.selected))}>{t.deleteSelected}</button>
          </div>
        </div>
        <p className="mt-1 text-sm text-slate-400">{t.crmTagsIntro}</p>
        {tagRows.length === 0 && <p className="mt-3 text-sm text-slate-500">{t.crmTagsEmpty}</p>}
        <ul className="mt-3 space-y-2">
          {tagRows.map((row, index) => (
            <li key={"tag-" + index} className="flex flex-wrap items-center gap-2 rounded bg-slate-900 p-2 text-sm">
              <input type="checkbox" checked={!!row.selected} aria-label={t.deleteSelected} onChange={(e) => patchTag(index, { selected: e.target.checked })} />
              <input className="w-40 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.tagLabel} value={row.label || ""} onChange={(e) => patchTag(index, { label: e.target.value })} />
              <input className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.phrases} value={row.phrases || ""} onChange={(e) => patchTag(index, { phrases: e.target.value })} />
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={!!row.explicitOnly} onChange={(e) => patchTag(index, { explicitOnly: e.target.checked })} />
                {t.explicitOnly}
              </label>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setTagRows(moveItem(tagRows, index, -1))}>{t.moveUp}</button>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setTagRows(moveItem(tagRows, index, 1))}>{t.moveDown}</button>
            </li>
          ))}
        </ul>
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!tagDirty || action.busy !== ""} onClick={saveTags}>
          {action.busy === "tags" && <BusySpinner />}
          {action.busy === "tags" ? t.knowledgeSaving : t.save}
          {action.busy === "tags" && <SavingDots />}
        </button>
        {action.busy === "tags" && <BusyLine label={t.knowledgeSaving} />}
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
                <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => deactivatePromo(promo.id)}>
                  {action.busy === "off:" + promo.id && <BusySpinner onDark />}
                  {action.busy === "off:" + promo.id ? t.actionWorking : t.deactivate}
                  {action.busy === "off:" + promo.id && <SavingDots />}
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
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!promoDirty || action.busy !== ""} onClick={addPromo}>
          {action.busy === "promo" && <BusySpinner />}
          {action.busy === "promo" ? t.actionWorking : t.addPromo}
          {action.busy === "promo" && <SavingDots />}
        </button>
        {(action.busy === "promo" || action.busy.indexOf("off:") === 0) && <BusyLine label={t.actionWorking} />}
      </div>
    </section>
  );
}

function Marketplace({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();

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
              <>
                <button
                  type="button"
                  className={"mt-3 inline-flex w-full items-center justify-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald}
                  disabled={action.busy !== ""}
                  onClick={async () => {
                    if (!action.start("hire:" + person.code)) return;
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
                    } finally {
                      action.finish();
                    }
                  }}
                >
                  {action.busy === "hire:" + person.code && <BusySpinner />}
                  {action.busy === "hire:" + person.code ? t.actionWorking : t.hireNow}
                  {action.busy === "hire:" + person.code && <SavingDots />}
                </button>
                {action.busy === "hire:" + person.code && <BusyLine label={t.actionWorking} />}
              </>
            ) : (
              <button type="button" className={"mt-3 w-full rounded bg-slate-800 px-3 py-2 text-sm text-slate-400 " + hoverSlate} disabled>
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

function StoredAnswers({ lead, title }: { lead: any; title: string }) {
  const profile = lead.profile || {};
  const rows = Object.keys(profile)
    .filter((key) => profile[key])
    .map((key) => ({ key, value: String(profile[key]) }));
  let custom: Record<string, string> = {};
  if (lead.customAnswers) {
    try {
      custom = JSON.parse(lead.customAnswers);
    } catch {
      custom = {};
    }
  }
  Object.keys(custom).forEach((key) => {
    if (custom[key]) rows.push({ key, value: String(custom[key]) });
  });
  if (rows.length === 0) return null;
  return (
    <div className="mt-2 w-full text-xs text-slate-400">
      <div className="mb-1 text-slate-300">{title}</div>
      <dl className="grid gap-1 sm:grid-cols-2">
        {rows.map((row) => (
          <div key={row.key}>
            <dt className="text-slate-500">{row.key}</dt>
            <dd>{row.value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

function moveItem<T>(rows: T[], index: number, dir: -1 | 1) {
  const next = index + dir;
  if (next < 0 || next >= rows.length) return rows;
  const copy = rows.slice();
  const item = copy[index];
  copy[index] = copy[next];
  copy[next] = item;
  return copy;
}

function Intake({ company, t }: { company: string; t: Record<string, string> }) {
  const [questions, setQuestions] = useState<any[]>([]);
  const [rules, setRules] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [intakeSnap, setIntakeSnap] = useState(intakeKey([], []));
  const action = useActionLock();
  const intakeDirty = intakeKey(questions, rules) !== intakeSnap;

  useEffect(() => {
    api("/api/settings/intake/" + company)
      .then((data) => {
        const nextQuestions = data.questions || [];
        const nextRules = data.handoverRules || [];
        setQuestions(nextQuestions);
        setRules(nextRules);
        setIntakeSnap(intakeKey(nextQuestions, nextRules));
      })
      .catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  function patchQuestion(index: number, patch: Record<string, unknown>) {
    setQuestions(questions.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }
  function patchRule(index: number, patch: Record<string, unknown>) {
    setRules(rules.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  async function save() {
    if (!intakeDirty) return;
    if (!action.start("save")) return;
    setError("");
    setNote("");
    try {
      const data = await api("/api/settings/intake/" + company, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          questions: questions.filter((row) => String(row.label || "").trim()),
          handoverRules: rules.filter((row) => String(row.label || "").trim() && String(row.phrases || "").trim())
        })
      });
      const nextQuestions = data.questions || [];
      const nextRules = data.handoverRules || [];
      setQuestions(nextQuestions);
      setRules(nextRules);
      setIntakeSnap(intakeKey(nextQuestions, nextRules));
      setNote(t.saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.intake}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.intakeIntro}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.questionsTitle}</h2>
          <div className="flex gap-2">
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(questions.concat([{ id: "", field: "", label: "", required: true, selected: false }]))}>{t.addRow}</button>
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(questions.filter((row) => !row.selected))}>{t.deleteSelected}</button>
          </div>
        </div>
        <ul className="mt-3 space-y-2">
          {questions.map((row, index) => (
            <li key={row.id || "q" + index} className="flex flex-wrap items-center gap-2 rounded bg-slate-900 p-2 text-sm">
              <input type="checkbox" checked={!!row.selected} aria-label={t.deleteSelected} onChange={(e) => patchQuestion(index, { selected: e.target.checked })} />
              <input className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.questionLabel} value={row.label || ""} onChange={(e) => patchQuestion(index, { label: e.target.value })} />
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={!!row.required} onChange={(e) => patchQuestion(index, { required: e.target.checked })} />
                {t.required}
              </label>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(moveItem(questions, index, -1))}>{t.moveUp}</button>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(moveItem(questions, index, 1))}>{t.moveDown}</button>
            </li>
          ))}
        </ul>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.handoverTitle}</h2>
          <div className="flex gap-2">
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(rules.concat([{ id: "", label: "", phrases: "", required: true, medical: false, selected: false }]))}>{t.addRow}</button>
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(rules.filter((row) => !row.selected))}>{t.deleteSelected}</button>
          </div>
        </div>
        <ul className="mt-3 space-y-2">
          {rules.map((row, index) => (
            <li key={row.id || "r" + index} className="flex flex-wrap items-center gap-2 rounded bg-slate-900 p-2 text-sm">
              <input type="checkbox" checked={!!row.selected} aria-label={t.deleteSelected} onChange={(e) => patchRule(index, { selected: e.target.checked })} />
              <input className="w-36 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.handoverTitle} value={row.label || ""} onChange={(e) => patchRule(index, { label: e.target.value })} />
              <input className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.phrases} value={row.phrases || ""} onChange={(e) => patchRule(index, { phrases: e.target.value })} />
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={row.required !== false} onChange={(e) => patchRule(index, { required: e.target.checked })} />
                {t.required}
              </label>
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={!!row.medical} onChange={(e) => patchRule(index, { medical: e.target.checked })} />
                {t.medical}
              </label>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(moveItem(rules, index, -1))}>{t.moveUp}</button>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(moveItem(rules, index, 1))}>{t.moveDown}</button>
            </li>
          ))}
        </ul>
      </div>

      <button type="button" className={"mt-4 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!intakeDirty || action.busy !== ""} onClick={save}>
        {action.busy === "save" && <BusySpinner />}
        {action.busy === "save" ? t.knowledgeSaving : t.save}
        {action.busy === "save" && <SavingDots />}
      </button>
      {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
    </section>
  );
}

function SavingDots() {
  return (
    <span className="inline-flex w-4" aria-hidden="true">
      <span className="animate-bounce [animation-delay:0ms]">.</span>
      <span className="animate-bounce [animation-delay:150ms]">.</span>
      <span className="animate-bounce [animation-delay:300ms]">.</span>
    </span>
  );
}

function Knowledge({ company, t }: { company: string; t: Record<string, string> }) {
  const [rows, setRows] = useState<KnowledgeRecord[]>([]);
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [textSnap, setTextSnap] = useState("\n");
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [quota, setQuota] = useState<{ used: number; included: number | null; paid: boolean; plan: string; unlimited: boolean } | null>(null);
  const [plansOpen, setPlansOpen] = useState(false);
  const [saving, setSaving] = useState<"" | "text" | "file">("");
  const [selected, setSelected] = useState<string[]>([]);
  const [openIds, setOpenIds] = useState<string[]>([]);
  const [deletingIds, setDeletingIds] = useState<string[]>([]);
  const knowledgeLock = useRef("");
  const upgrade = useActionLock();
  const textNow = title + "\n" + content;
  const textDirty = (title.trim() !== "" || content.trim() !== "") && textNow !== textSnap;
  const deleting = deletingIds.length > 0;
  const selectionDeleting = deleting && selected.length > 0 && deletingIds.length === selected.length && deletingIds.every((id) => selected.includes(id));
  const locked = saving !== "" || deleting || upgrade.busy !== "";
  const allSelected = rows.length > 0 && rows.every((row) => selected.includes(row.id));

  async function load() {
    const data = await api("/api/knowledge/" + company);
    const chunks = data.chunks || [];
    const next = groupKnowledge(chunks);
    setRows(next);
    setSelected((prev) => prev.filter((id) => next.some((row) => row.id === id)));
    setOpenIds((prev) => prev.filter((id) => next.some((row) => row.id === id)));
    setQuota({
      used: typeof data.used === "number" ? data.used : chunks.length,
      included: typeof data.included === "number" ? data.included : data.unlimited === true ? null : 10,
      paid: data.paid === true,
      plan: data.plan || "REGULAR",
      unlimited: data.unlimited === true
    });
  }

  useEffect(() => {
    setQuota(null);
    setSelected([]);
    setOpenIds([]);
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  async function saveText() {
    if (!textDirty || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "text";
    setError("");
    setNote("");
    setSaving("text");
    try {
      const data = await api("/api/ingest", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, title, content, source: "manual" })
      });
      setContent("");
      setTextSnap(title + "\n");
      setNote(t.saved + (data.chunks ? " · " + data.chunks : ""));
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setSaving("");
    }
  }

  async function upload() {
    if (!file || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "file";
    setError("");
    setNote("");
    setSaving("file");
    try {
      const form = new FormData();
      form.set("tenantCode", company);
      form.set("title", title || file.name);
      form.set("file", file);
      const data = await api("/api/ingest/file", { method: "POST", body: form });
      setFile(null);
      setNote(t.saved + (data.chunks ? " · " + data.chunks : ""));
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setSaving("");
    }
  }

  function toggleSelected(id: string) {
    setSelected((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : prev.concat(id)));
  }

  function toggleAll() {
    setSelected(allSelected ? [] : rows.map((row) => row.id));
  }

  function toggleOpen(id: string) {
    setOpenIds((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : prev.concat(id)));
  }

  async function removeRows(targets: KnowledgeRecord[]) {
    if (!targets.length || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "delete";
    setError("");
    setNote("");
    const rowIds = targets.map((row) => row.id);
    setDeletingIds(rowIds);
    const tokens: string[] = [];
    for (let i = 0; i < targets.length; i++) {
      const row = targets[i];
      if (row.documentKey) tokens.push(row.documentKey);
      else for (let n = 0; n < row.chunkIds.length; n++) tokens.push(String(row.chunkIds[n]));
    }
    try {
      await api("/api/knowledge/" + company + "/delete", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ids: tokens })
      });
      setSelected((prev) => prev.filter((id) => rowIds.indexOf(id) < 0));
      setOpenIds((prev) => prev.filter((id) => rowIds.indexOf(id) < 0));
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setDeletingIds([]);
    }
  }

  async function subscribe(plan: string) {
    if (knowledgeLock.current || !upgrade.start(plan)) return;
    setError("");
    setNote("");
    try {
      const data = await api("/api/knowledge/" + company + "/subscribe", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ plan })
      });
      if (data.checkoutUrl) {
        window.location.href = data.checkoutUrl;
        return;
      }
      setError("Card payment is not ready.");
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      upgrade.finish();
    }
  }

  return (
    <section>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold">{t.knowledge}</h1>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.knowledgeIntro}</p>
        </div>
        <button type="button" className={"rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 " + hoverEmerald} onClick={() => setPlansOpen(true)}>
          {t.knowledgeSubscribe}
        </button>
      </div>
      {quota && (
        <p className="mt-2 text-sm text-slate-300">
          {quota.unlimited
            ? t.knowledgeCountPaid.replace("{n}", String(quota.used))
            : t.knowledgeCount.replace("{n}", String(quota.used)).replace("{max}", String(quota.included))}
        </p>
      )}
      {plansOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={() => { if (!upgrade.held()) setPlansOpen(false); }}>
          <div className="mt-16 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl" onClick={(event) => event.stopPropagation()}>
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-lg">{t.knowledgeSubscribe}</h2>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 " + hoverSlate} aria-label="Close" onClick={() => { if (!upgrade.held()) setPlansOpen(false); }}>×</button>
            </div>
            <p className="mt-3 text-sm text-slate-400">{t.tierMonthly}</p>
            {upgrade.busy !== "" && <BusyLine label={t.actionUpgrading} />}
            <div className="mt-4 grid gap-2">
              {[
                { id: "REGULAR", title: t.knowledgeRegular, detail: t.knowledgeRegularDetail },
                { id: "PREMIUM", title: t.knowledgePremium, detail: t.knowledgePremiumDetail },
                { id: "VIP", title: t.knowledgeVip, detail: t.knowledgeVipDetail }
              ].map((plan) => {
                const current = quota && quota.plan ? quota.plan : "REGULAR";
                const higher = tierRank(plan.id) > tierRank(current);
                return (
                  <div key={plan.id} className={`rounded-xl border px-3 py-3 ${current === plan.id ? "border-teal-400 bg-teal-950" : "border-slate-800 bg-slate-900"}`}>
                    <div className="flex items-center justify-between gap-3">
                      <div className="font-medium">{plan.title}{current === plan.id ? " · " + t.knowledgeCurrent : ""}</div>
                      {higher && (
                        <button type="button" className={"inline-flex shrink-0 items-center gap-2 rounded bg-emerald-400 px-3 py-1 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={locked} onClick={() => subscribe(plan.id)}>
                          {upgrade.busy === plan.id && <BusySpinner />}
                          {upgrade.busy === plan.id ? t.actionUpgrading : t.tierUpgrade}
                          {upgrade.busy === plan.id && <SavingDots />}
                        </button>
                      )}
                    </div>
                    <div className="text-sm text-slate-400">{plan.detail}</div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <input
          className="w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
          placeholder={t.knowledgeTitle}
          value={title}
          onChange={(e) => setTitle(e.target.value)}
        />
        <textarea
          className="mt-3 h-36 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
          placeholder={t.knowledgeText}
          value={content}
          onChange={(e) => setContent(e.target.value)}
        />
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!textDirty || locked} onClick={saveText}>
          {saving === "text" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
          {saving === "text" ? t.knowledgeSaving : t.knowledgeSave}
          {saving === "text" && <SavingDots />}
        </button>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <label className="block text-sm text-slate-300">{t.knowledgeFile}</label>
        <input
          className="mt-2 block text-sm"
          type="file"
          accept=".pdf,.doc,.docx,.jpg,.jpeg,.png,.txt"
          onChange={(e) => setFile(e.target.files?.[0] || null)}
        />
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={locked || !file} onClick={upload}>
          {saving === "file" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
          {saving === "file" ? t.knowledgeSaving : t.knowledgeUpload}
          {saving === "file" && <SavingDots />}
        </button>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.knowledgeStored}</h2>
          {rows.length > 0 && (
            <div className="flex flex-wrap items-center gap-2">
              <label className="flex items-center gap-2 text-xs text-slate-400">
                <input type="checkbox" checked={allSelected} aria-label={t.knowledgeSelectAll} disabled={locked} onChange={toggleAll} />
                {t.knowledgeSelectAll}
              </label>
              <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={selected.length === 0 || locked} onClick={() => removeRows(rows.filter((row) => selected.includes(row.id)))}>
                {selectionDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                {selectionDeleting ? t.knowledgeDeleting : t.deleteSelected}
                {selectionDeleting && <SavingDots />}
              </button>
            </div>
          )}
        </div>
        {saving !== "" && (
          <div className="mt-3 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
            <span className="h-4 w-4 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
            <span>{t.knowledgeSaving}<SavingDots /></span>
          </div>
        )}
        {deleting && (
          <div className="mt-3 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
            <span className="h-4 w-4 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
            <span>{t.knowledgeDeleting}<SavingDots /></span>
          </div>
        )}
        <ul className="mt-3 space-y-2 text-sm">
          {rows.length === 0 && <li className="text-slate-500">{t.knowledgeEmpty}</li>}
          {rows.map((row, index) => {
            const rowDeleting = deletingIds.includes(row.id);
            const shown = previewKnowledge(row.content);
            const open = openIds.includes(row.id);
            const body = open || !shown.truncated ? row.content : shown.text;
            return (
              <li key={row.id} className="flex items-start gap-2 rounded bg-slate-900 px-3 py-2">
                <input className="mt-1" type="checkbox" checked={selected.includes(row.id)} aria-label={t.deleteSelected} disabled={locked} onChange={() => toggleSelected(row.id)} />
                <div className="min-w-0 flex-1">
                  <div className="font-medium">
                    <span className="mr-2 text-slate-500">{index + 1}.</span>
                    {row.title}
                    {row.parts > 1 && <span className="ml-2 text-xs font-normal text-slate-500">{t.knowledgeParts.replace("{n}", String(row.parts))}</span>}
                  </div>
                  {row.source && row.source !== row.title && row.source !== "manual" && <div className="mt-1 text-xs text-slate-500">{row.source}</div>}
                  {body && <p className={"mt-2 whitespace-pre-wrap break-words text-sm text-slate-300 " + (open ? "max-h-96 overflow-y-auto" : "")}>{body}</p>}
                  {shown.truncated && (
                    <button type="button" className="mt-1 text-xs text-teal-300" aria-expanded={open} onClick={() => toggleOpen(row.id)}>
                      {open ? t.knowledgeHide : t.knowledgeShow}
                    </button>
                  )}
                </div>
                <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={locked} onClick={() => removeRows([row])}>
                  {rowDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                  {rowDeleting ? t.knowledgeDeleting : t.knowledgeRemove}
                  {rowDeleting && <SavingDots />}
                </button>
              </li>
            );
          })}
        </ul>
      </div>
    </section>
  );
}

function PromoSchedulePage({ company, t }: { company: string; t: Record<string, string> }) {
  const empty = { id: null as number | null, promotionId: "", mode: "monthly", dayOfMonth: "1", intervalDays: "7", runOn: "", enabled: true };
  const [promos, setPromos] = useState<any[]>([]);
  const [rows, setRows] = useState<any[]>([]);
  const [form, setForm] = useState(empty);
  const [scheduleSnap, setScheduleSnap] = useState(() => promoScheduleKey(empty));
  const scheduleDirty = form.promotionId !== "" && promoScheduleKey(form) !== scheduleSnap;
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const action = useActionLock();

  async function load() {
    const [promoData, scheduleData] = await Promise.all([
      api("/api/promotions/" + company),
      api("/api/promo-schedules/" + company)
    ]);
    setPromos(promoData.promotions || []);
    setRows(scheduleData.schedules || []);
  }

  useEffect(() => {
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  function modeLabel(mode: string) {
    if (mode === "monthly") return t.promoScheduleMonthly;
    if (mode === "every-n-days") return t.promoScheduleEvery;
    if (mode === "once") return t.promoScheduleOnce;
    return t.promoScheduleInterest;
  }

  function periodText(row: any) {
    if (row.mode === "monthly") return t.promoScheduleDay + " " + (row.dayOfMonth || "—");
    if (row.mode === "every-n-days") return t.promoScheduleEvery.replace("N", String(row.intervalDays || "—"));
    if (row.mode === "once") return (row.runOn || "—");
    return t.promoScheduleInterestHint;
  }

  async function save() {
    if (!scheduleDirty) return;
    if (!action.start("save")) return;
    setError("");
    setNote("");
    const body = {
      promotionId: Number(form.promotionId),
      mode: form.mode,
      dayOfMonth: form.mode === "monthly" ? Number(form.dayOfMonth) : null,
      intervalDays: form.mode === "every-n-days" ? Number(form.intervalDays) : null,
      runOn: form.mode === "once" ? form.runOn : null,
      enabled: form.enabled
    };
    try {
      if (form.id) {
        await api("/api/promo-schedules/" + company + "/" + form.id, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body)
        });
      } else {
        await api("/api/promo-schedules/" + company, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body)
        });
      }
      setForm(empty);
      setScheduleSnap(promoScheduleKey(empty));
      setNote(t.saved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function remove(id: number) {
    if (!action.start("delete:" + id)) return;
    setError("");
    setNote("");
    try {
      await api("/api/promo-schedules/" + company + "/" + id, { method: "DELETE" });
      if (form.id === id) {
        setForm(empty);
        setScheduleSnap(promoScheduleKey(empty));
      }
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  function edit(row: any) {
    const next = {
      id: row.id,
      promotionId: String(row.promotionId || ""),
      mode: row.mode || "monthly",
      dayOfMonth: row.dayOfMonth ? String(row.dayOfMonth) : "1",
      intervalDays: row.intervalDays ? String(row.intervalDays) : "7",
      runOn: row.runOn || "",
      enabled: row.enabled !== false
    };
    setForm(next);
    setScheduleSnap(promoScheduleKey(next));
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.promoSchedule}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.promoScheduleIntro}</p>
      <p className="mt-2 max-w-3xl text-sm text-slate-500">{t.promoScheduleHint}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        {promos.length === 0 && <p className="mb-3 text-sm text-slate-500">{t.promoScheduleNone}</p>}
        <div className="grid gap-2 md:grid-cols-2">
          <label className="block text-sm text-slate-300">
            {t.promoSchedulePick}
            <select
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
              value={form.promotionId}
              onChange={(e) => setForm({ ...form, promotionId: e.target.value })}
            >
              <option value="">{t.promoSchedulePick}</option>
              {promos.map((promo) => (
                <option key={promo.id} value={promo.id}>
                  {promo.title}{promo.active ? "" : " (" + t.inactive + ")"}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm text-slate-300">
            {t.promoScheduleMode}
            <select
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
              value={form.mode}
              onChange={(e) => setForm({ ...form, mode: e.target.value })}
            >
              <option value="monthly">{t.promoScheduleMonthly}</option>
              <option value="every-n-days">{t.promoScheduleEvery}</option>
              <option value="once">{t.promoScheduleOnce}</option>
              <option value="interest">{t.promoScheduleInterest}</option>
            </select>
          </label>
          {form.mode === "monthly" && (
            <label className="block text-sm text-slate-300">
              {t.promoScheduleDay}
              <input
                className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                type="number"
                min={1}
                max={31}
                value={form.dayOfMonth}
                onChange={(e) => setForm({ ...form, dayOfMonth: e.target.value })}
              />
            </label>
          )}
          {form.mode === "every-n-days" && (
            <label className="block text-sm text-slate-300">
              {t.promoScheduleInterval}
              <input
                className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                type="number"
                min={1}
                max={366}
                value={form.intervalDays}
                onChange={(e) => setForm({ ...form, intervalDays: e.target.value })}
              />
            </label>
          )}
          {form.mode === "once" && (
            <label className="block text-sm text-slate-300">
              {t.promoScheduleDate}
              <input
                className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                type="date"
                value={form.runOn}
                onChange={(e) => setForm({ ...form, runOn: e.target.value })}
              />
            </label>
          )}
          {form.mode === "interest" && (
            <p className="self-end text-sm text-slate-400">{t.promoScheduleInterestHint}</p>
          )}
        </div>
        <label className="mt-3 flex items-center gap-2 text-sm text-slate-300">
          <input type="checkbox" checked={form.enabled} onChange={(e) => setForm({ ...form, enabled: e.target.checked })} />
          {t.promoScheduleEnabled}
        </label>
        <div className="mt-3 flex gap-2">
          <button type="button" className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!scheduleDirty || action.busy !== ""} onClick={save}>
            {action.busy === "save" && <BusySpinner />}
            {action.busy === "save" ? t.knowledgeSaving : t.promoScheduleSave}
            {action.busy === "save" && <SavingDots />}
          </button>
          {form.id && (
            <button type="button" className={"rounded bg-slate-800 px-3 py-2 text-sm " + hoverSlate} onClick={() => { setForm(empty); setScheduleSnap(promoScheduleKey(empty)); }}>
              {t.promoScheduleCancel}
            </button>
          )}
        </div>
        {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">{t.promoScheduleSaved}</h2>
        {action.busy.indexOf("delete:") === 0 && <BusyLine label={t.knowledgeDeleting} />}
        <ul className="mt-3 space-y-2 text-sm">
          {rows.length === 0 && <li className="text-slate-500">{t.promoScheduleEmpty}</li>}
          {rows.map((row) => (
            <li key={row.id} className="rounded bg-slate-900 px-3 py-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="font-medium">{row.promotionTitle || t.promoSchedulePick}</div>
                  <div className="text-xs text-slate-400">{modeLabel(row.mode)} · {periodText(row)}</div>
                  <div className="text-xs text-slate-500">
                    {row.enabled ? t.active : t.inactive}
                    {row.lastRunAt ? " · " + t.promoScheduleLast + " " + row.lastRunAt : ""}
                  </div>
                </div>
                <div className="flex gap-2">
                  <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => edit(row)}>
                    {t.promoScheduleEdit}
                  </button>
                  <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => remove(row.id)}>
                    {action.busy === "delete:" + row.id && <BusySpinner onDark />}
                    {action.busy === "delete:" + row.id ? t.knowledgeDeleting : t.promoScheduleDelete}
                    {action.busy === "delete:" + row.id && <SavingDots />}
                  </button>
                </div>
              </div>
            </li>
          ))}
        </ul>
      </div>
    </section>
  );
}

function Card({ label, value, hint }: { label: string; value: number | string; hint?: string }) {
  return (
    <div className="min-w-0 rounded-2xl border border-slate-800 bg-[#101624] px-4 py-4">
      <div className="break-words text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
      <div className="mt-3 break-words text-3xl font-semibold tracking-tight text-white">{value}</div>
      {hint && <p className="mt-2 break-words text-xs text-slate-500">{hint}</p>}
    </div>
  );
}
