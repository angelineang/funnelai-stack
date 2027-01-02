import { useEffect, useMemo, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";

const card = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-card";
const input = "w-full rounded-lg border border-slate-700 bg-[#0d1424] px-3 py-2 text-sm text-slate-100";
const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold disabled:opacity-50";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-amber-100 disabled:opacity-50";
const chipOn = "rounded-full bg-gold-grad px-3 py-1.5 text-xs font-bold text-[#1a1206]";
const chipOff = "rounded-full border border-slate-700 px-3 py-1.5 text-xs font-semibold text-slate-300";
const label = "mb-1 block text-xs font-bold uppercase tracking-wide text-amber-200/80";

const STR: Record<string, Record<string, string>> = {
  en: {
    title: "WhatsApp Campaigns", intro: "Broadcast an approved WhatsApp template to opted-in contacts, with cost shown before you send and bookings/revenue tracked after.",
    distinction: "Promo event = the offer / stamp definition. Campaign = the WhatsApp broadcast that sends that promo to an audience. Create the offer once in Promo event, then broadcast it here.",
    sentMonth: "Sent · this month", campaigns: "campaigns", readRate: "Read rate", deliveredRead: "Delivered → read",
    replies: "Replies", botWindow: "Bot answers in the 24h window", revenue: "Revenue attributed", fromBookings: "From campaign conversions",
    tabCampaigns: "Campaigns", tabAutomations: "Automations", tabTemplates: "Templates", tabAudience: "Audience & opt-in",
    newCampaign: "New campaign", builderSub: "Pick a promo (optional), an approved template and an opted-in audience — cost updates live.",
    name: "Campaign name", promo: "Linked promo event (offer)", noPromo: "No promo — plain broadcast",
    promoHint: "Selecting a promo pre-fills the name and template variables from the offer. The promo itself is managed in Promo event, not here.",
    template: "Approved template", noTemplate: "No templates yet — sync or create one in the Templates tab.",
    audience: "Audience segment · opted-in only", allOptedIn: "All opted-in", pastCustomers: "Past customers",
    leadsNoBooking: "Leads, no booking", stampMembers: "VIP · stamp members", contacts: "contacts",
    channel: "Channel", stage: "CRM stage", tag: "CRM tag contains", converted: "Converted", stamp: "Stamp members only",
    any: "Any", yes: "Yes", no: "No", variables: "Template variables", varNameHint: "{name} = each customer's name",
    sendTime: "Send time", sendNow: "Send now", schedule: "Schedule", draft: "Save draft",
    compliance: "Compliance built in: only contacts with recorded opt-in receive campaigns, opt-outs are excluded again at send time, STOP replies opt out instantly, and only Meta-approved templates can send. Replies open the free 24-hour window — booking still needs team confirmation.",
    previewConfirm: "Preview & confirm", saveDraft: "Save draft", costEstimate: "Cost estimate", recipients: "Recipients",
    category: "Template category", feePer: "Est. Meta fee / message", estTotal: "Estimated total",
    costNote: "Estimate only — actual Meta per-message fees are confirmed in your WhatsApp billing. Shown before you send, never after.",
    confirmTitle: "Confirm campaign", excluded: "Excluded", exclOptOut: "opted out", exclUnknown: "no opt-in recorded",
    exclNoPhone: "no WhatsApp number", exclDup: "duplicate number", confirmSend: "Confirm & send", confirmSchedule: "Confirm & schedule",
    cancel: "Cancel", close: "Close", recent: "Campaigns", noCampaigns: "No campaigns yet. Build your first one above.",
    sent: "Sent", read: "Read", failed: "Failed", skipped: "Skipped", conversions: "Conversions",
    detail: "Campaign detail", linkedPromo: "Linked promo event", bookingsAfter: "Bookings after send",
    bookingsConfirmed: "team-confirmed", stampCards: "Stamp cards (recipients)", stampRedeemed: "redeemed after send",
    manualRevenue: "Other revenue (RM)", save: "Save", recipientList: "Recipients", markConverted: "Converted",
    revenueRm: "Revenue RM", sendNowBtn: "Send now", cancelBtn: "Cancel campaign", deleteBtn: "Delete",
    templatesTitle: "WhatsApp templates", templatesSub: "Templates must be approved by Meta before broadcast. Sync pulls approval status from your WhatsApp Business Account.",
    sync: "Sync from Meta", waba: "WhatsApp Business Account ID", wabaHint: "Meta Business Suite → WhatsApp accounts. Needed to sync/create templates; or set META_WABA_ID on the server.",
    createTemplate: "Create template", tplName: "Name (lowercase_with_underscores)", tplLang: "Language", tplCategory: "Category",
    tplBody: "Body — use {{1}}, {{2}} for variables", tplButtons: "Quick-reply buttons (one per line, max 3)",
    submitTemplate: "Save & submit to Meta", noTemplates: "No templates yet.",
    audienceTitle: "Audience & opt-in", audienceSub: "Campaigns only send to contacts with recorded opt-in. Mark consent you collected (counter, form, chat), or customers can reply START / STOP on WhatsApp.",
    optedIn: "Opted in", optedOut: "Opted out", unknown: "Not recorded", optInFilter: "Opt-in status",
    bulkOptIn: "Mark filtered contacts opted in", attest: "These contacts agreed to receive WhatsApp offers from us.",
    contact: "Contact", phone: "WhatsApp number", status: "Status", lastMessage: "Last message",
    loading: "Loading campaigns…", scheduledFor: "Scheduled", draftSaved: "Draft saved.", campaignSent: "Campaign sending — stats update as Meta receipts arrive.",
    campaignScheduled: "Campaign scheduled.", templateNote: "Template saved.", synced: "Templates synced from Meta.",
    optInUpdated: "Opt-in updated.", bulkDone: "contacts updated.", mockNote: "Mock Meta is on — sends are simulated, no real WhatsApp messages go out.",
    tokenMissing: "META_ACCESS_TOKEN is not set on the server — live sends will fail until it is added.",
    wabaMissing: "No WhatsApp Business Account ID yet — template sync/create needs it (below, Templates tab).",
    yourBusiness: "Your Business", online: "online · WhatsApp Business", previewPlaceholder: "Pick a template to preview the message.",
    duplicateWarn: "Possible duplicate", notApproved: "This template is not approved by Meta yet, so it cannot be broadcast.",
    starters: "Create starter templates", startersSub: "One click creates promo_offer, birthday_treat, winback, stamp_reward_ready, no_show_recovery, abandoned_enquiry and review_request in English, Bahasa Malaysia and Chinese, and submits them to Meta for approval. appointment_reminder is created automatically by booking reminders.",
    startersGuide: "How templates work: 1) Create starter templates (or sync existing ones). 2) Meta reviews them — usually minutes to a day. 3) Click Sync from Meta to refresh APPROVED / PENDING / REJECTED status. 4) Only APPROVED templates can broadcast. Rejected templates show Meta's reason and must be fixed in Meta Business Suite.",
    startersDone: "Starter templates submitted — sync later to check Meta approval.",
    birthdayTitle: "Birthday automation", birthdaySub: "Every day at 9am, opted-in contacts with a birthday get the birthday_treat template. One per person per year; STOP/opt-out always honoured.",
    birthdayEnable: "Enable birthday automation", birthdayTreat: "Birthday treat (fills {{3}})", birthdayTreatPh: "e.g. RM50 off any treatment this month",
    birthdayDays: "Send days before birthday (0 = on the day)", birthdayTemplate: "Birthday template",
    birthdayPreview: "Preview", birthdayDue: "due next run", birthdayWith: "contacts with birthday saved",
    birthdayLast: "Last run", birthdaySent: "sent", birthdayRunNow: "Run now", birthdaySaved: "Birthday settings saved.",
    birthdayNotApproved: "Birthday template is not approved by Meta yet — create starter templates, wait for approval, then sync.",
    birthdayCol: "Birthday", birthdaySave: "Save",
    recoveryTitle: "Recovery automations", recoverySub: "Owner-enabled follow-ups in one place: no-show, abandoned enquiry (including abandoned carts from Catalog) and review request. Only opted-in contacts; a reply, new booking, completed visit or STOP stops the follow-up. Inside 24h a free-text message sends; outside 24h only an approved template sends.",
    recNoShow: "No-show recovery", recNoShowSub: "After a missed appointment, invite the customer to rebook.",
    recAbandoned: "Abandoned enquiry", recAbandonedSub: "Enquired then went silent without booking — also covers abandoned carts via the Catalog recovery hook (no duplicate setup).",
    recReview: "Review request", recReviewSub: "After a completed visit, ask for a review.",
    recEnable: "Enable", recDelay: "Delay (hours)", recCap: "Daily cap", recTemplate: "Template (outside 24h)",
    recReviewUrl: "Review link (optional, fills the review message)", recSaved: "Recovery settings saved.",
    recRunNow: "Run recovery now", recNotApproved: "Template not approved by Meta yet — create starter templates, wait for approval, then sync. Outside-24h sends stay blocked until then.",
    recHistory: "Recovery history", recNoHistory: "No recovery messages yet. Enable one above; history and results appear here.",
    recResults: "Results", recSent: "sent", recReplied: "replied", recBooked: "booked", recCompleted: "completed",
    recStopped: "stopped", recFailed: "failed", recCustomer: "Customer", recKind: "Type", recStatus: "Status",
    recWhen: "When", recResult: "Result", recLastRun: "Last run",
    lastInteraction: "Last interaction", within24h: "Within 24 hours", within7d: "Within 7 days",
    within30d: "Within 30 days", over30d: "Over 30 days ago", never: "Never messaged",
    bookingStatus: "Latest booking", bookingNone: "No booking yet", bookingPending: "Waiting for team confirm",
    bookingConfirmedOpt: "Confirmed", bookingCompleted: "Completed", bookingCancelled: "Cancelled / declined",
    bookingNoShow: "No-show",
    dripTitle: "Drip follow-ups (optional)", dripSub: "Extra approved-template messages sent days after the first. Each step re-checks opt-in — anyone who replies STOP is skipped. Same variables as above.",
    dripAdd: "Add follow-up step", dripRemove: "Remove", dripStep: "Step", dripDelay: "Days after first send",
    ownerConfirm: "I am the owner/admin. I checked the recipient count and cost, and I confirm this send.",
    inside24h: "Inside 24h window", outside24h: "Outside 24h (approved template required)",
    windowNote: "WhatsApp only allows free-text replies inside 24 hours of the customer's last message. Broadcasts always use a Meta-approved template, so outside-window recipients are covered.",
    firstSend: "First send", totalAllSteps: "Total, all steps", stepsCount: "follow-up step(s)",
    optHistory: "History", optSource: "Source", noHistory: "No opt-in changes recorded yet.",
    confirmedBy: "Confirmed by"
  },
  ms: {
    title: "Kempen WhatsApp", intro: "Hantar templat WhatsApp yang diluluskan kepada kontak yang opt-in, dengan kos ditunjuk sebelum hantar dan tempahan/hasil dijejak selepasnya.",
    distinction: "Acara promosi = definisi tawaran / setem. Kempen = siaran WhatsApp yang menghantar promosi itu kepada audiens. Cipta tawaran sekali di Acara promosi, kemudian siarkan di sini.",
    sentMonth: "Dihantar · bulan ini", campaigns: "kempen", readRate: "Kadar dibaca", deliveredRead: "Dihantar → dibaca",
    replies: "Balasan", botWindow: "Bot jawab dalam tetingkap 24 jam", revenue: "Hasil dikaitkan", fromBookings: "Daripada penukaran kempen",
    tabCampaigns: "Kempen", tabAutomations: "Automasi", tabTemplates: "Templat", tabAudience: "Audiens & opt-in",
    newCampaign: "Kempen baharu", builderSub: "Pilih promosi (pilihan), templat diluluskan dan audiens opt-in — kos dikemas kini secara langsung.",
    name: "Nama kempen", promo: "Acara promosi berkaitan (tawaran)", noPromo: "Tiada promosi — siaran biasa",
    promoHint: "Memilih promosi mengisi nama dan pemboleh ubah templat daripada tawaran. Promosi itu sendiri diurus di Acara promosi, bukan di sini.",
    template: "Templat diluluskan", noTemplate: "Belum ada templat — segerak atau cipta dalam tab Templat.",
    audience: "Segmen audiens · opt-in sahaja", allOptedIn: "Semua opt-in", pastCustomers: "Pelanggan lepas",
    leadsNoBooking: "Prospek, belum tempah", stampMembers: "VIP · ahli setem", contacts: "kontak",
    channel: "Saluran", stage: "Peringkat CRM", tag: "Tag CRM mengandungi", converted: "Sudah jadi pelanggan", stamp: "Ahli setem sahaja",
    any: "Semua", yes: "Ya", no: "Tidak", variables: "Pemboleh ubah templat", varNameHint: "{name} = nama setiap pelanggan",
    sendTime: "Masa hantar", sendNow: "Hantar sekarang", schedule: "Jadualkan", draft: "Simpan draf",
    compliance: "Pematuhan terbina: hanya kontak dengan opt-in direkod menerima kempen, opt-out dikecualikan semula semasa hantar, balasan STOP opt-out serta-merta, dan hanya templat diluluskan Meta boleh dihantar. Balasan membuka tetingkap percuma 24 jam — tempahan masih perlu pengesahan pasukan.",
    previewConfirm: "Pratonton & sahkan", saveDraft: "Simpan draf", costEstimate: "Anggaran kos", recipients: "Penerima",
    category: "Kategori templat", feePer: "Anggaran fi Meta / mesej", estTotal: "Jumlah anggaran",
    costNote: "Anggaran sahaja — fi sebenar Meta disahkan dalam bil WhatsApp anda. Ditunjuk sebelum hantar, bukan selepas.",
    confirmTitle: "Sahkan kempen", excluded: "Dikecualikan", exclOptOut: "opt-out", exclUnknown: "tiada opt-in direkod",
    exclNoPhone: "tiada nombor WhatsApp", exclDup: "nombor pendua", confirmSend: "Sahkan & hantar", confirmSchedule: "Sahkan & jadualkan",
    cancel: "Batal", close: "Tutup", recent: "Kempen", noCampaigns: "Belum ada kempen. Bina yang pertama di atas.",
    sent: "Dihantar", read: "Dibaca", failed: "Gagal", skipped: "Dilangkau", conversions: "Penukaran",
    detail: "Butiran kempen", linkedPromo: "Acara promosi berkaitan", bookingsAfter: "Tempahan selepas hantar",
    bookingsConfirmed: "disahkan pasukan", stampCards: "Kad setem (penerima)", stampRedeemed: "ditebus selepas hantar",
    manualRevenue: "Hasil lain (RM)", save: "Simpan", recipientList: "Penerima", markConverted: "Jadi pelanggan",
    revenueRm: "Hasil RM", sendNowBtn: "Hantar sekarang", cancelBtn: "Batalkan kempen", deleteBtn: "Padam",
    templatesTitle: "Templat WhatsApp", templatesSub: "Templat mesti diluluskan Meta sebelum siaran. Segerak menarik status kelulusan daripada Akaun Perniagaan WhatsApp anda.",
    sync: "Segerak dari Meta", waba: "ID Akaun Perniagaan WhatsApp", wabaHint: "Meta Business Suite → akaun WhatsApp. Perlu untuk segerak/cipta templat; atau tetapkan META_WABA_ID pada pelayan.",
    createTemplate: "Cipta templat", tplName: "Nama (huruf_kecil_dengan_garis_bawah)", tplLang: "Bahasa", tplCategory: "Kategori",
    tplBody: "Isi — guna {{1}}, {{2}} untuk pemboleh ubah", tplButtons: "Butang balasan pantas (satu setiap baris, maks 3)",
    submitTemplate: "Simpan & hantar ke Meta", noTemplates: "Belum ada templat.",
    audienceTitle: "Audiens & opt-in", audienceSub: "Kempen hanya dihantar kepada kontak dengan opt-in direkod. Tandakan persetujuan yang anda kumpul (kaunter, borang, chat), atau pelanggan boleh balas START / STOP di WhatsApp.",
    optedIn: "Opt-in", optedOut: "Opt-out", unknown: "Belum direkod", optInFilter: "Status opt-in",
    bulkOptIn: "Tandakan kontak ditapis sebagai opt-in", attest: "Kontak ini bersetuju menerima tawaran WhatsApp daripada kami.",
    contact: "Kontak", phone: "Nombor WhatsApp", status: "Status", lastMessage: "Mesej terakhir",
    loading: "Memuatkan kempen…", scheduledFor: "Dijadualkan", draftSaved: "Draf disimpan.", campaignSent: "Kempen sedang dihantar — statistik dikemas kini apabila resit Meta tiba.",
    campaignScheduled: "Kempen dijadualkan.", templateNote: "Templat disimpan.", synced: "Templat disegerakkan dari Meta.",
    optInUpdated: "Opt-in dikemas kini.", bulkDone: "kontak dikemas kini.", mockNote: "Mock Meta aktif — hantaran disimulasi, tiada mesej WhatsApp sebenar dihantar.",
    tokenMissing: "META_ACCESS_TOKEN belum ditetapkan pada pelayan — hantaran sebenar akan gagal sehingga ditambah.",
    wabaMissing: "Belum ada ID Akaun Perniagaan WhatsApp — segerak/cipta templat memerlukannya (tab Templat di bawah).",
    yourBusiness: "Perniagaan Anda", online: "dalam talian · WhatsApp Business", previewPlaceholder: "Pilih templat untuk pratonton mesej.",
    duplicateWarn: "Mungkin pendua", notApproved: "Templat ini belum diluluskan Meta, jadi tidak boleh disiarkan.",
    starters: "Cipta templat permulaan", startersSub: "Satu klik mencipta promo_offer, birthday_treat, winback, stamp_reward_ready, no_show_recovery, abandoned_enquiry dan review_request dalam Bahasa Inggeris, Bahasa Malaysia dan Cina, dan menghantarnya ke Meta untuk kelulusan. appointment_reminder dicipta automatik oleh peringatan tempahan.",
    startersGuide: "Cara templat berfungsi: 1) Cipta templat permulaan (atau segerak yang sedia ada). 2) Meta menyemaknya — biasanya beberapa minit hingga sehari. 3) Klik Segerak dari Meta untuk status APPROVED / PENDING / REJECTED. 4) Hanya templat APPROVED boleh disiarkan. Templat ditolak menunjukkan sebab Meta dan mesti dibaiki dalam Meta Business Suite.",
    startersDone: "Templat permulaan dihantar — segerak kemudian untuk semak kelulusan Meta.",
    birthdayTitle: "Automasi hari lahir", birthdaySub: "Setiap hari 9 pagi, kontak opt-in yang menyambut hari lahir menerima templat birthday_treat. Sekali seorang setahun; STOP/opt-out sentiasa dihormati.",
    birthdayEnable: "Aktifkan automasi hari lahir", birthdayTreat: "Hadiah hari lahir (mengisi {{3}})", birthdayTreatPh: "cth. diskaun RM50 untuk mana-mana rawatan bulan ini",
    birthdayDays: "Hantar hari sebelum hari lahir (0 = pada hari itu)", birthdayTemplate: "Templat hari lahir",
    birthdayPreview: "Pratonton", birthdayDue: "akan dihantar larian seterusnya", birthdayWith: "kontak dengan hari lahir disimpan",
    birthdayLast: "Larian terakhir", birthdaySent: "dihantar", birthdayRunNow: "Jalankan sekarang", birthdaySaved: "Tetapan hari lahir disimpan.",
    birthdayNotApproved: "Templat hari lahir belum diluluskan Meta — cipta templat permulaan, tunggu kelulusan, kemudian segerak.",
    birthdayCol: "Hari lahir", birthdaySave: "Simpan",
    recoveryTitle: "Automasi pemulihan", recoverySub: "Susulan yang diaktifkan pemilik di satu tempat: tidak hadir, pertanyaan terbengkalai (termasuk troli terbengkalai dari Katalog) dan permintaan ulasan. Hanya kontak opt-in; balasan, tempahan baharu, kunjungan selesai atau STOP menghentikan susulan. Dalam 24 jam mesej teks bebas dihantar; luar 24 jam hanya templat diluluskan dihantar.",
    recNoShow: "Pemulihan tidak hadir", recNoShowSub: "Selepas temujanji terlepas, jemput pelanggan tempah semula.",
    recAbandoned: "Pertanyaan terbengkalai", recAbandonedSub: "Bertanya kemudian senyap tanpa tempahan — juga meliputi troli terbengkalai melalui hook pemulihan Katalog (tiada tetapan pendua).",
    recReview: "Permintaan ulasan", recReviewSub: "Selepas kunjungan selesai, minta ulasan.",
    recEnable: "Aktifkan", recDelay: "Lengah (jam)", recCap: "Had harian", recTemplate: "Templat (luar 24 jam)",
    recReviewUrl: "Pautan ulasan (pilihan, mengisi mesej ulasan)", recSaved: "Tetapan pemulihan disimpan.",
    recRunNow: "Jalankan pemulihan sekarang", recNotApproved: "Templat belum diluluskan Meta — cipta templat permulaan, tunggu kelulusan, kemudian segerak. Hantaran luar 24 jam kekal disekat sehingga itu.",
    recHistory: "Sejarah pemulihan", recNoHistory: "Belum ada mesej pemulihan. Aktifkan satu di atas; sejarah dan hasil akan muncul di sini.",
    recResults: "Hasil", recSent: "dihantar", recReplied: "dibalas", recBooked: "ditempah", recCompleted: "selesai",
    recStopped: "dihentikan", recFailed: "gagal", recCustomer: "Pelanggan", recKind: "Jenis", recStatus: "Status",
    recWhen: "Bila", recResult: "Hasil", recLastRun: "Larian terakhir",
    lastInteraction: "Interaksi terakhir", within24h: "Dalam 24 jam", within7d: "Dalam 7 hari",
    within30d: "Dalam 30 hari", over30d: "Lebih 30 hari lalu", never: "Belum pernah mesej",
    bookingStatus: "Tempahan terkini", bookingNone: "Belum ada tempahan", bookingPending: "Menunggu pengesahan pasukan",
    bookingConfirmedOpt: "Disahkan", bookingCompleted: "Selesai", bookingCancelled: "Dibatalkan / ditolak",
    bookingNoShow: "Tidak hadir",
    dripTitle: "Susulan drip (pilihan)", dripSub: "Mesej templat diluluskan tambahan dihantar beberapa hari selepas yang pertama. Setiap langkah menyemak semula opt-in — sesiapa yang balas STOP akan dilangkau. Pemboleh ubah sama seperti di atas.",
    dripAdd: "Tambah langkah susulan", dripRemove: "Buang", dripStep: "Langkah", dripDelay: "Hari selepas hantaran pertama",
    ownerConfirm: "Saya pemilik/admin. Saya telah semak bilangan penerima dan kos, dan saya sahkan hantaran ini.",
    inside24h: "Dalam tetingkap 24 jam", outside24h: "Luar 24 jam (templat diluluskan diperlukan)",
    windowNote: "WhatsApp hanya membenarkan balasan teks bebas dalam 24 jam selepas mesej terakhir pelanggan. Siaran sentiasa menggunakan templat diluluskan Meta, jadi penerima luar tetingkap dilindungi.",
    firstSend: "Hantaran pertama", totalAllSteps: "Jumlah, semua langkah", stepsCount: "langkah susulan",
    optHistory: "Sejarah", optSource: "Sumber", noHistory: "Belum ada perubahan opt-in direkod.",
    confirmedBy: "Disahkan oleh"
  },
  zh: {
    title: "WhatsApp 活动", intro: "向已订阅联系人广播已批准的 WhatsApp 模板，发送前显示费用，发送后追踪预约与收入。",
    distinction: "促销活动 = 优惠 / 集章定义。活动（Campaign）= 把该促销广播给受众的 WhatsApp 发送。优惠在「促销活动」里创建一次，然后在这里广播。",
    sentMonth: "本月已发送", campaigns: "个活动", readRate: "已读率", deliveredRead: "送达 → 已读",
    replies: "回复", botWindow: "机器人在 24 小时窗口内回复", revenue: "归因收入", fromBookings: "来自活动转化",
    tabCampaigns: "活动", tabAutomations: "自动化", tabTemplates: "模板", tabAudience: "受众与订阅",
    newCampaign: "新建活动", builderSub: "选择促销（可选）、已批准模板和已订阅受众 — 费用实时更新。",
    name: "活动名称", promo: "关联促销活动（优惠）", noPromo: "无促销 — 普通广播",
    promoHint: "选择促销会用优惠内容预填名称和模板变量。促销本身在「促销活动」里管理，不在这里。",
    template: "已批准模板", noTemplate: "还没有模板 — 在「模板」页同步或创建。",
    audience: "受众分组 · 仅限已订阅", allOptedIn: "全部已订阅", pastCustomers: "老客户",
    leadsNoBooking: "未预约线索", stampMembers: "VIP · 集章会员", contacts: "位联系人",
    channel: "渠道", stage: "CRM 阶段", tag: "CRM 标签包含", converted: "已转化", stamp: "仅集章会员",
    any: "全部", yes: "是", no: "否", variables: "模板变量", varNameHint: "{name} = 每位客户姓名",
    sendTime: "发送时间", sendNow: "立即发送", schedule: "定时发送", draft: "保存草稿",
    compliance: "内置合规：只有记录了订阅的联系人才会收到活动，发送时再次排除退订者，回复 STOP 立即退订，且只有 Meta 已批准模板可发送。回复开启免费 24 小时窗口 — 预约仍需团队确认。",
    previewConfirm: "预览并确认", saveDraft: "保存草稿", costEstimate: "费用估算", recipients: "接收人数",
    category: "模板类别", feePer: "预计 Meta 每条费用", estTotal: "预计总额",
    costNote: "仅为估算 — 实际 Meta 每条费用以 WhatsApp 账单为准。发送前显示，绝不事后才说。",
    confirmTitle: "确认活动", excluded: "已排除", exclOptOut: "已退订", exclUnknown: "无订阅记录",
    exclNoPhone: "无 WhatsApp 号码", exclDup: "重复号码", confirmSend: "确认并发送", confirmSchedule: "确认并定时",
    cancel: "取消", close: "关闭", recent: "活动列表", noCampaigns: "还没有活动。在上方创建第一个。",
    sent: "已发送", read: "已读", failed: "失败", skipped: "跳过", conversions: "转化",
    detail: "活动详情", linkedPromo: "关联促销活动", bookingsAfter: "发送后预约",
    bookingsConfirmed: "团队已确认", stampCards: "集章卡（接收者）", stampRedeemed: "发送后兑换",
    manualRevenue: "其他收入 (RM)", save: "保存", recipientList: "接收者", markConverted: "已转化",
    revenueRm: "收入 RM", sendNowBtn: "立即发送", cancelBtn: "取消活动", deleteBtn: "删除",
    templatesTitle: "WhatsApp 模板", templatesSub: "模板须经 Meta 批准才能广播。同步会从你的 WhatsApp 商业账户拉取批准状态。",
    sync: "从 Meta 同步", waba: "WhatsApp 商业账户 ID", wabaHint: "Meta Business Suite → WhatsApp 账户。同步/创建模板需要它；或在服务器设置 META_WABA_ID。",
    createTemplate: "创建模板", tplName: "名称（小写_下划线）", tplLang: "语言", tplCategory: "类别",
    tplBody: "正文 — 用 {{1}}、{{2}} 表示变量", tplButtons: "快速回复按钮（每行一个，最多 3 个）",
    submitTemplate: "保存并提交 Meta", noTemplates: "还没有模板。",
    audienceTitle: "受众与订阅", audienceSub: "活动只发送给有订阅记录的联系人。标记你收集到的同意（柜台、表单、聊天），或客户可在 WhatsApp 回复 START / STOP。",
    optedIn: "已订阅", optedOut: "已退订", unknown: "未记录", optInFilter: "订阅状态",
    bulkOptIn: "将筛选联系人标记为已订阅", attest: "这些联系人同意接收我们的 WhatsApp 优惠。",
    contact: "联系人", phone: "WhatsApp 号码", status: "状态", lastMessage: "最后消息",
    loading: "加载活动中…", scheduledFor: "已定时", draftSaved: "草稿已保存。", campaignSent: "活动发送中 — Meta 回执到达后统计会更新。",
    campaignScheduled: "活动已定时。", templateNote: "模板已保存。", synced: "模板已从 Meta 同步。",
    optInUpdated: "订阅状态已更新。", bulkDone: "位联系人已更新。", mockNote: "Mock Meta 已开启 — 发送为模拟，不会真的发 WhatsApp 消息。",
    tokenMissing: "服务器未设置 META_ACCESS_TOKEN — 添加前真实发送会失败。",
    wabaMissing: "还没有 WhatsApp 商业账户 ID — 模板同步/创建需要它（见下方模板页）。",
    yourBusiness: "你的商家", online: "在线 · WhatsApp Business", previewPlaceholder: "选择模板预览消息。",
    duplicateWarn: "可能重复", notApproved: "此模板尚未获 Meta 批准，不能广播。",
    starters: "创建入门模板包", startersSub: "一键创建 promo_offer、birthday_treat、winback、stamp_reward_ready、no_show_recovery、abandoned_enquiry、review_request（英文、马来文、中文），并提交 Meta 批准。appointment_reminder 由预约提醒自动创建。",
    startersGuide: "模板流程：1）创建入门模板（或同步已有模板）。2）Meta 审核 — 通常几分钟到一天。3）点「从 Meta 同步」刷新 APPROVED / PENDING / REJECTED 状态。4）只有 APPROVED 模板可广播。被拒模板会显示 Meta 原因，需在 Meta Business Suite 修正。",
    startersDone: "入门模板已提交 — 稍后同步查看 Meta 批准状态。",
    birthdayTitle: "生日自动化", birthdaySub: "每天早上 9 点，已订阅且当天生日的联系人会收到 birthday_treat 模板。每人每年一次；STOP/退订永远尊重。",
    birthdayEnable: "启用生日自动化", birthdayTreat: "生日礼物（填入 {{3}}）", birthdayTreatPh: "例如：本月任何疗程减 RM50",
    birthdayDays: "提前几天发送（0 = 生日当天）", birthdayTemplate: "生日模板",
    birthdayPreview: "预览", birthdayDue: "下次运行将发送", birthdayWith: "位联系人已存生日",
    birthdayLast: "上次运行", birthdaySent: "已发送", birthdayRunNow: "立即运行", birthdaySaved: "生日设置已保存。",
    birthdayNotApproved: "生日模板尚未获 Meta 批准 — 先创建入门模板，等批准后同步。",
    birthdayCol: "生日", birthdaySave: "保存",
    recoveryTitle: "挽回自动化", recoverySub: "店主启用的跟进都在这里：未到店、咨询后沉默（包括 Catalog 的弃购购物车）、请求评价。只发给已订阅联系人；回复、新预约、已完成到店或 STOP 都会停止跟进。24 小时内发自由文本；24 小时外只发已批准模板。",
    recNoShow: "未到店挽回", recNoShowSub: "错过预约后，邀请客户重新预约。",
    recAbandoned: "咨询沉默挽回", recAbandonedSub: "咨询后沉默且未预约 — 也涵盖 Catalog 弃购钩子的购物车（不重复设置）。",
    recReview: "请求评价", recReviewSub: "到店完成后，请客户留下评价。",
    recEnable: "启用", recDelay: "延迟（小时）", recCap: "每日上限", recTemplate: "模板（24 小时外）",
    recReviewUrl: "评价链接（可选，填入评价消息）", recSaved: "挽回设置已保存。",
    recRunNow: "立即运行挽回", recNotApproved: "模板尚未获 Meta 批准 — 先创建入门模板，等批准后同步。在此之前 24 小时外发送会被阻止。",
    recHistory: "挽回记录", recNoHistory: "还没有挽回消息。在上方启用一个；记录和结果会显示在这里。",
    recResults: "结果", recSent: "已发送", recReplied: "已回复", recBooked: "已预约", recCompleted: "已完成",
    recStopped: "已停止", recFailed: "失败", recCustomer: "客户", recKind: "类型", recStatus: "状态",
    recWhen: "时间", recResult: "结果", recLastRun: "上次运行",
    lastInteraction: "最后互动", within24h: "24 小时内", within7d: "7 天内",
    within30d: "30 天内", over30d: "30 天前", never: "从未发消息",
    bookingStatus: "最近预约", bookingNone: "尚无预约", bookingPending: "等待团队确认",
    bookingConfirmedOpt: "已确认", bookingCompleted: "已完成", bookingCancelled: "已取消 / 被拒绝",
    bookingNoShow: "未到店",
    dripTitle: "滴灌跟进（可选）", dripSub: "首条之后隔几天再发的已批准模板消息。每一步都会重新检查订阅 — 回复 STOP 的人会被跳过。变量与上方相同。",
    dripAdd: "添加跟进步骤", dripRemove: "移除", dripStep: "步骤", dripDelay: "首条后几天",
    ownerConfirm: "我是店主/管理员。我已核对接收人数和费用，并确认发送。",
    inside24h: "24 小时窗口内", outside24h: "24 小时窗口外（需要已批准模板）",
    windowNote: "WhatsApp 只允许在客户最后消息后 24 小时内自由回复。广播一律使用 Meta 已批准模板，所以窗口外接收者也合规。",
    firstSend: "首条发送", totalAllSteps: "全部步骤总计", stepsCount: "个跟进步骤",
    optHistory: "记录", optSource: "来源", noHistory: "尚无订阅变更记录。",
    confirmedBy: "确认人"
  }
};

function fmtDate(iso: string) {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur", day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });
}
function rm(value: any) {
  return "RM " + Number(value || 0).toFixed(2);
}
function statusPill(status: string) {
  const base = "rounded-full px-2 py-0.5 text-[11px] font-bold ";
  if (status === "APPROVED" || status === "SENT" || status === "READ" || status === "REPLIED") return base + "bg-emerald-500/20 text-emerald-200";
  if (status === "FAILED" || status === "REJECTED") return base + "bg-rose-500/20 text-rose-200";
  if (status === "PENDING" || status === "SCHEDULED" || status === "SENDING" || status === "PARTIAL") return base + "bg-amber-500/20 text-amber-200";
  return base + "bg-slate-600/40 text-slate-300";
}

export function CampaignsPage({ company, lang }: { company: string; lang: string }) {
  const s = STR[lang] || STR.en;
  const [data, setData] = useState<any>(null);
  const [tab, setTab] = useRememberedTab("campaignsTab", "campaigns", ["campaigns", "automations", "templates", "audience"] as const);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [audienceLoading, setAudienceLoading] = useState(false);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [name, setName] = useState("");
  const [promoId, setPromoId] = useState("");
  const [templateId, setTemplateId] = useState("");
  const [segment, setSegment] = useState<any>({ channel: "any", stage: "any", tag: "", converted: "any", stamp: "any", optIn: "opted_in", lastInteraction: "any", bookingStatus: "any" });
  const [preset, setPreset] = useState("all");
  const [variables, setVariables] = useState<string[]>([]);
  const [mode, setMode] = useState<"now" | "schedule" | "draft">("now");
  const [scheduleAt, setScheduleAt] = useState("");
  const [preview, setPreview] = useState<any>(null);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [builderOpen, setBuilderOpen] = useState(false);
  const [autoEdit, setAutoEdit] = useState<string | null>(null);
  const [detail, setDetail] = useState<any>(null);
  const [manualRevenue, setManualRevenue] = useState("");
  const [requestId, setRequestId] = useState(() => "req-" + Math.random().toString(36).slice(2) + Date.now());
  const [tplForm, setTplForm] = useState({ name: "", language: "en", category: "MARKETING", bodyText: "", buttons: "" });
  const [wabaId, setWabaId] = useState("");
  const [contacts, setContacts] = useState<any[]>([]);
  const [audFilter, setAudFilter] = useState({ channel: "any", stage: "any", tag: "", optIn: "any", converted: "any", lastInteraction: "any", bookingStatus: "any" });
  const [attest, setAttest] = useState(false);
  const [wabaSaved, setWabaSaved] = useState("");
  const [bday, setBday] = useState<any>({ enabled: false, treat: "", daysBefore: 0, templateName: "birthday_treat" });
  const [bdaySaved, setBdaySaved] = useState<any>(null);
  const recDefault = { no_show: { enabled: false, delayHours: 2, dailyCap: 50, templateName: "no_show_recovery" },
    abandoned: { enabled: false, delayHours: 24, dailyCap: 50, templateName: "abandoned_enquiry" },
    review: { enabled: false, delayHours: 24, dailyCap: 50, templateName: "review_request" }, reviewUrl: "" };
  const [rec, setRec] = useState<any>(recDefault);
  const [recSavedState, setRecSavedState] = useState<any>(null);
  const [starterResult, setStarterResult] = useState<any>(null);
  const [dripSteps, setDripSteps] = useState<any[]>([]);
  const [ownerTick, setOwnerTick] = useState(false);
  const [detailTick, setDetailTick] = useState(false);
  const [historyFor, setHistoryFor] = useState<any>(null);
  const busyRef = useRef(false);

  const templates = data?.templates || [];
  const promos = data?.promos || [];
  const template = templates.find((t: any) => String(t.id) === templateId);
  const promo = promos.find((p: any) => String(p.id) === promoId);

  async function load() {
    const overview = await api("/api/campaigns/" + company);
    setData(overview);
    setWabaId(overview.wabaId || "");
    setWabaSaved(overview.wabaId || "");
    if (overview.birthday) {
      const form = { enabled: !!overview.birthday.enabled, treat: overview.birthday.treat || "",
        daysBefore: overview.birthday.daysBefore ?? 0, templateName: overview.birthday.templateName || "birthday_treat" };
      setBday(form); setBdaySaved(form);
    }
    if (overview.recovery) {
      const pick = (k: string, d: any) => ({ enabled: !!overview.recovery[k]?.enabled,
        delayHours: overview.recovery[k]?.delayHours ?? d.delayHours,
        dailyCap: overview.recovery[k]?.dailyCap ?? d.dailyCap,
        templateName: overview.recovery[k]?.templateName || d.templateName });
      const form = { no_show: pick("no_show", recDefault.no_show),
        abandoned: pick("abandoned", recDefault.abandoned),
        review: pick("review", recDefault.review),
        reviewUrl: overview.recovery.reviewUrl || "" };
      setRec(form); setRecSavedState(form);
    }
    return overview;
  }
  async function reloadInitial() {
    setError("");
    if (!data) setInitialLoading(true);
    try {
      const overview = await load();
      const fromPromo = sessionStorage.getItem("campaignPromoId");
      if (fromPromo) {
        sessionStorage.removeItem("campaignPromoId");
        const found = (overview.promos || []).find((p: any) => String(p.id) === fromPromo);
        if (found) { applyPromo(found, overview); setBuilderOpen(true); }
      }
      const firstApproved = (overview.templates || []).find((t: any) => t.status === "APPROVED")
        || (overview.templates || [])[0];
      if (firstApproved) setTemplateId(String(firstApproved.id));
    } catch (e: any) {
      setError(e.message || "Failed to load");
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  function applyPromo(found: any, overview?: any) {
    setPromoId(String(found.id));
    setName(found.title || "");
    const count = template?.variableCount || 2;
    const vars: string[] = [];
    for (let i = 0; i < count; i++) {
      if (i === 0) vars.push("{name}");
      else if (i === 1) vars.push(found.title || "");
      else if (i === 2) vars.push(found.details || (found.endsOn ? "Until " + found.endsOn : ""));
      else vars.push("");
    }
    setVariables(vars);
    void overview;
  }

  useEffect(() => {
    if (!template) return;
    setVariables((prev) => {
      const next: string[] = [];
      for (let i = 0; i < (template.variableCount || 0); i++) {
        next.push(prev[i] !== undefined && prev[i] !== "" ? prev[i]
          : i === 0 ? "{name}" : i === 1 && promo ? promo.title : i === 2 && promo ? (promo.details || "") : "");
      }
      return next;
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [templateId]);

  useEffect(() => {
    if (!data) return;
    api("/api/campaigns/" + company + "/preview", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ segment, templateId: templateId ? Number(templateId) : null,
        dripSteps: dripSteps.filter((d: any) => d.templateId).map((d: any) => ({ delayDays: Number(d.delayDays) || 0, templateId: Number(d.templateId) })) })
    }).then(setPreview).catch(() => setPreview(null));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [segment, templateId, dripSteps, data?.presets?.optedIn]);

  const previewText = useMemo(() => {
    if (!template?.bodyText) return s.previewPlaceholder;
    let text = template.bodyText;
    variables.forEach((value, i) => {
      text = text.split("{{" + (i + 1) + "}}").join(value === "{name}" ? "Aisha" : value || "{{" + (i + 1) + "}}");
    });
    return text;
  }, [template, variables, s]);

  async function run(fn: () => Promise<any>, okMsg: string) {
    if (busyRef.current) return null;
    busyRef.current = true;
    setBusy(true); setError("");
    try {
      const result = await fn();
      setNote(okMsg);
      await load();
      return result;
    } catch (e: any) {
      setError(e.message || "Failed");
      return null;
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  function applyPreset(key: string) {
    setPreset(key);
    const base: any = { channel: "any", stage: "any", tag: "", converted: "any", stamp: "any", optIn: "opted_in", lastInteraction: "any", bookingStatus: "any" };
    if (key === "past") base.converted = "yes";
    if (key === "leads") base.converted = "no";
    if (key === "stamp") base.stamp = "yes";
    setSegment(base);
  }

  async function createCampaign(sendMode: string) {
    const body: any = {
      name, promotionId: promoId ? Number(promoId) : null,
      templateId: templateId ? Number(templateId) : null,
      segment, variables, mode: sendMode, clientRequestId: requestId,
      ownerConfirmed: sendMode !== "draft" && ownerTick,
      dripSteps: dripSteps.filter((d: any) => d.templateId)
        .map((d: any) => ({ delayDays: Number(d.delayDays) || 0, templateId: Number(d.templateId) }))
    };
    if (sendMode === "schedule") {
      body.scheduledAt = scheduleAt ? new Date(scheduleAt).toISOString() : null;
    }
    const created = await run(() => api("/api/campaigns/" + company, {
      method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body)
    }), sendMode === "draft" ? s.draftSaved : sendMode === "schedule" ? s.campaignScheduled : s.campaignSent);
    if (created) {
      setConfirmOpen(false);
      setBuilderOpen(false);
      setOwnerTick(false);
      setRequestId("req-" + Math.random().toString(36).slice(2) + Date.now());
      setDetail(created);
      setManualRevenue(created.manualRevenueRm != null ? String(created.manualRevenueRm) : "");
    }
  }

  async function openDetail(id: number) {
    try {
      const found = await api("/api/campaigns/" + company + "/" + id);
      setDetail(found);
      setManualRevenue(found.manualRevenueRm != null ? String(found.manualRevenueRm) : "");
    } catch (e: any) {
      setError(e.message || "Failed");
    }
  }

  async function loadAudience() {
    const query = "?channel=" + audFilter.channel + "&stage=" + audFilter.stage
      + "&tag=" + encodeURIComponent(audFilter.tag) + "&optIn=" + audFilter.optIn
      + "&converted=" + audFilter.converted + "&lastInteraction=" + audFilter.lastInteraction
      + "&bookingStatus=" + audFilter.bookingStatus;
    setAudienceLoading(true);
    try {
      const result = await api("/api/campaigns/" + company + "/audience" + query);
      setContacts(result.contacts || []);
    } finally {
      setAudienceLoading(false);
    }
  }
  useEffect(() => {
    if (tab === "audience") loadAudience().catch((e: any) => setError(e.message || "Failed"));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tab, audFilter]);

  const month = data?.month || {};
  const presets = data?.presets || {};

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="font-display text-3xl text-ivory">{s.title}</h1>
        <p className="mt-1 text-sm text-slate-400">{s.intro}</p>
        <p className="mt-2 rounded-xl border border-[rgba(216,180,106,.35)] bg-[#171204] px-4 py-3 text-sm text-amber-100">{s.distinction}</p>
      </div>
      {error && <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{(s as any).retry || "Retry"}</button></div>}
      {note && <div className="rounded-xl border border-[rgba(216,180,106,.4)] bg-[#171204] px-4 py-3 text-sm text-amber-100">{note}</div>}
      {data?.mockMeta && <div className="rounded-xl border border-sky-500/40 bg-sky-950/40 px-4 py-3 text-sm text-sky-200">{s.mockNote}</div>}
      {data && !data.mockMeta && !data.tokenConfigured && <div className="rounded-xl border border-amber-500/40 bg-amber-950/40 px-4 py-3 text-sm text-amber-200">{s.tokenMissing}</div>}
      {data && !data.wabaConfigured && <div className="rounded-xl border border-amber-500/40 bg-amber-950/40 px-4 py-3 text-sm text-amber-200">{s.wabaMissing}</div>}

      {initialLoading && !data
        ? <SkeletonCards count={4} gridClassName="grid gap-3 md:grid-cols-4" />
        : data && (
      <div className="grid gap-3 md:grid-cols-4">
        {[ 
          [s.sentMonth, String(month.sent || 0), (month.campaigns || 0) + " " + s.campaigns],
          [s.readRate, (month.readRate || 0) + "%", s.deliveredRead],
          [s.replies, String(month.replied || 0), s.botWindow],
          [s.revenue, rm(month.revenueRm), s.fromBookings]
        ].map(([k, v, d]) => (
          <div key={k} className={card}>
            <div className="text-xs font-bold uppercase tracking-wide text-slate-400">{k}</div>
            <div className="mt-1 text-2xl font-extrabold text-ivory">{v}</div>
            <div className="text-xs text-slate-500">{d}</div>
          </div>
        ))}
      </div>
        )}

      <div className="flex flex-wrap gap-2">
        {([["campaigns", s.tabCampaigns], ["automations", s.tabAutomations], ["templates", s.tabTemplates], ["audience", s.tabAudience]] as const).map(([key, text]) => (
          <button key={key} className={tab === key ? goldBtn : ghostBtn} onClick={() => setTab(key)}>{text}</button>
        ))}
      </div>

      {initialLoading && !data && (
        <div className="space-y-5">
          <SkeletonCards count={2} gridClassName="grid gap-5 lg:grid-cols-2" />
          <SkeletonRows count={4} />
        </div>
      )}
      {data && tab === "campaigns" && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-lg font-bold text-ivory">{s.recent}</h2>
            <button type="button" className={goldBtn} onClick={() => setBuilderOpen(true)}>+ {s.newCampaign}</button>
          </div>
          <div className={card}>
            <h2 className="text-lg font-bold text-ivory">{s.recent}</h2>
            {(data.campaigns || []).length === 0 && <p className="mt-2 text-sm text-slate-500">{s.noCampaigns}</p>}
            <div className="mt-2 divide-y divide-slate-800">
              {(data.campaigns || []).map((c: any) => (
                <button key={c.id} onClick={() => openDetail(c.id)} className="grid w-full gap-2 py-3 text-left md:grid-cols-[minmax(0,1.6fr)_repeat(4,minmax(70px,.6fr))_auto] md:items-center">
                  <span>
                    <b className="text-sm text-ivory">{c.name}</b>
                    <span className="block text-xs text-slate-500">
                      {c.dripStep > 1 ? s.dripStep + " " + c.dripStep + " · " : ""}{c.promo ? c.promo.title + " · " : ""}{c.templateName} · {c.category}
                      {c.scheduledAt && c.status === "SCHEDULED" ? " · " + s.scheduledFor + " " + fmtDate(c.scheduledAt) : ""}
                      {c.sentAt ? " · " + fmtDate(c.sentAt) : ""}
                    </span>
                    <span className="mt-1 block h-1.5 max-w-[260px] overflow-hidden rounded-full bg-slate-800">
                      <span className="block h-full rounded-full bg-gold-grad" style={{ width: (c.stats?.readRate || 0) + "%" }} />
                    </span>
                  </span>
                  <span><b className="block text-ivory">{c.stats?.sent ?? c.recipientCount ?? 0}</b><span className="text-[11px] uppercase text-slate-500">{s.sent}</span></span>
                  <span><b className="block text-ivory">{c.stats?.readRate ?? 0}%</b><span className="text-[11px] uppercase text-slate-500">{s.read}</span></span>
                  <span><b className="block text-ivory">{c.stats?.replied ?? 0}</b><span className="text-[11px] uppercase text-slate-500">{s.replies}</span></span>
                  <span><b className="block text-ivory">{rm(c.stats?.revenueRm)}</b><span className="text-[11px] uppercase text-slate-500">{s.revenue}</span></span>
                  <span className={statusPill(c.status)}>{c.status}</span>
                </button>
              ))}
            </div>
          </div>
        </>
      )}
      {data && builderOpen && (
        <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => { if (!busy) setBuilderOpen(false); }}>
          <div className="mt-4 w-full max-w-6xl" role="dialog" aria-modal="true" aria-label={s.newCampaign} onClick={(e) => e.stopPropagation()}>
            <div className="mb-2 flex justify-end">
              <button type="button" className="rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label={s.close} disabled={busy} onClick={() => setBuilderOpen(false)}>×</button>
            </div>
          <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1.5fr)_minmax(260px,1fr)]">
            <div className={card}>
              <h2 className="text-lg font-bold text-ivory">{s.newCampaign}</h2>
              <p className="text-sm text-slate-400">{s.builderSub}</p>
              <div className="mt-4 space-y-4">
                <div>
                  <span className={label}>{s.name}</span>
                  <input className={input} value={name} onChange={(e) => setName(e.target.value)} placeholder={promo?.title || "August promo — past customers"} />
                </div>
                <div>
                  <span className={label}>{s.promo}</span>
                  <select className={input} value={promoId} onChange={(e) => {
                    const found = promos.find((p: any) => String(p.id) === e.target.value);
                    if (found) applyPromo(found); else setPromoId("");
                  }}>
                    <option value="">{s.noPromo}</option>
                    {promos.map((p: any) => (
                      <option key={p.id} value={p.id}>{p.title} · {p.category}{p.category === "stamp" && p.stampGoal ? " · " + p.stampGoal : ""}{p.endsOn ? " · → " + p.endsOn : ""}</option>
                    ))}
                  </select>
                  <p className="mt-1 text-xs text-slate-500">{s.promoHint}</p>
                </div>
                <div>
                  <span className={label}>{s.template}</span>
                  {templates.length === 0 && <p className="text-sm text-amber-200">{s.noTemplate}</p>}
                  <div className="space-y-2">
                    {templates.map((t: any) => (
                      <button key={t.id} onClick={() => setTemplateId(String(t.id))}
                        className={"block w-full rounded-xl border p-3 text-left " + (String(t.id) === templateId ? "border-[rgba(216,180,106,.7)] bg-[#171204]" : "border-slate-800 bg-[#0d1424]")}>
                        <b className="text-sm text-ivory">{t.name}</b>{" "}
                        <span className={statusPill(t.category === "MARKETING" ? "PENDING" : "DRAFT")}>{t.category}</span>{" "}
                        <span className={statusPill(t.status)}>{t.status}</span>{" "}
                        <span className="text-xs text-slate-500">{t.language} · {rm(t.rateRm)}</span>
                        <p className="mt-1 line-clamp-2 text-xs text-slate-400">{t.bodyText}</p>
                      </button>
                    ))}
                  </div>
                  {template && template.status !== "APPROVED" && <p className="mt-1 text-xs text-amber-200">{s.notApproved}</p>}
                </div>
                <div>
                  <span className={label}>{s.audience}</span>
                  <div className="flex flex-wrap gap-2">
                    {([["all", s.allOptedIn, presets.allOptedIn], ["past", s.pastCustomers, presets.pastCustomers],
                      ["leads", s.leadsNoBooking, presets.leadsNoBooking], ["stamp", s.stampMembers, presets.stampMembers]] as const).map(([key, text, count]) => (
                      <button key={key} className={preset === key ? chipOn : chipOff} onClick={() => applyPreset(key)}>
                        {text} · {count ?? 0} {s.contacts}
                      </button>
                    ))}
                  </div>
                  <div className="mt-3 grid gap-3 md:grid-cols-3">
                    <div><span className={label}>{s.channel}</span>
                      <select className={input} value={segment.channel} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, channel: e.target.value }); }}>
                        <option value="any">{s.any}</option><option value="whatsapp">WhatsApp</option>
                        <option value="facebook">Facebook</option><option value="instagram">Instagram</option>
                      </select></div>
                    <div><span className={label}>{s.stage}</span>
                      <select className={input} value={segment.stage} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, stage: e.target.value }); }}>
                        <option value="any">{s.any}</option>
                        {["NEW", "ENGAGED", "INTERESTED", "BOOKING_REQUESTED", "BOOKED", "CONVERTED", "LOST"].map((stage) => <option key={stage} value={stage}>{stage}</option>)}
                      </select></div>
                    <div><span className={label}>{s.tag}</span>
                      <input className={input} value={segment.tag} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, tag: e.target.value }); }} /></div>
                    <div><span className={label}>{s.converted}</span>
                      <select className={input} value={segment.converted} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, converted: e.target.value }); }}>
                        <option value="any">{s.any}</option><option value="yes">{s.yes}</option><option value="no">{s.no}</option>
                      </select></div>
                    <div><span className={label}>{s.stamp}</span>
                      <select className={input} value={segment.stamp} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, stamp: e.target.value }); }}>
                        <option value="any">{s.any}</option><option value="yes">{s.yes}</option>
                      </select></div>
                    <div><span className={label}>{s.lastInteraction}</span>
                      <select className={input} value={segment.lastInteraction} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, lastInteraction: e.target.value }); }}>
                        <option value="any">{s.any}</option><option value="within_24h">{s.within24h}</option>
                        <option value="within_7d">{s.within7d}</option><option value="within_30d">{s.within30d}</option>
                        <option value="over_30d">{s.over30d}</option><option value="never">{s.never}</option>
                      </select></div>
                    <div><span className={label}>{s.bookingStatus}</span>
                      <select className={input} value={segment.bookingStatus} onChange={(e) => { setPreset("custom"); setSegment({ ...segment, bookingStatus: e.target.value }); }}>
                        <option value="any">{s.any}</option><option value="none">{s.bookingNone}</option>
                        <option value="pending">{s.bookingPending}</option><option value="confirmed">{s.bookingConfirmedOpt}</option>
                        <option value="completed">{s.bookingCompleted}</option><option value="cancelled">{s.bookingCancelled}</option>
                        <option value="no_show">{s.bookingNoShow}</option>
                      </select></div>
                  </div>
                </div>
                <div>
                  <span className={label}>{s.dripTitle}</span>
                  <p className="mb-2 text-xs text-slate-500">{s.dripSub}</p>
                  <div className="space-y-2">
                    {dripSteps.map((d: any, i: number) => (
                      <div key={i} className="grid gap-2 md:grid-cols-[auto_140px_minmax(0,1fr)_auto] md:items-end">
                        <span className="text-sm font-bold text-amber-200">{s.dripStep} {i + 2}</span>
                        <div><span className={label}>{s.dripDelay}</span>
                          <input className={input} type="number" min={1} max={90} value={d.delayDays}
                            onChange={(e) => setDripSteps(dripSteps.map((x: any, j: number) => j === i ? { ...x, delayDays: e.target.value } : x))} /></div>
                        <div><span className={label}>{s.template}</span>
                          <select className={input} value={d.templateId}
                            onChange={(e) => setDripSteps(dripSteps.map((x: any, j: number) => j === i ? { ...x, templateId: e.target.value } : x))}>
                            <option value="">—</option>
                            {templates.map((t: any) => (
                              <option key={t.id} value={t.id}>{t.name} · {t.language} · {t.status}</option>
                            ))}
                          </select></div>
                        <button type="button" className="text-sm font-semibold text-rose-300"
                          onClick={() => setDripSteps(dripSteps.filter((_: any, j: number) => j !== i))}>{s.dripRemove}</button>
                      </div>
                    ))}
                  </div>
                  {dripSteps.length < 4 && (
                    <button type="button" className={ghostBtn + " mt-2"}
                      onClick={() => setDripSteps([...dripSteps, { delayDays: dripSteps.length ? Number(dripSteps[dripSteps.length - 1].delayDays || 3) + 4 : 3, templateId: templateId }])}>
                      {s.dripAdd}
                    </button>
                  )}
                </div>
                {variables.length > 0 && (
                  <div>
                    <span className={label}>{s.variables} · {s.varNameHint}</span>
                    <div className="grid gap-2 md:grid-cols-2">
                      {variables.map((value, i) => (
                        <input key={i} className={input} value={value} placeholder={"{{" + (i + 1) + "}}"}
                          onChange={(e) => setVariables(variables.map((v, j) => j === i ? e.target.value : v))} />
                      ))}
                    </div>
                  </div>
                )}
                <div>
                  <span className={label}>{s.sendTime}</span>
                  <div className="flex flex-wrap gap-2">
                    {([["now", s.sendNow], ["schedule", s.schedule], ["draft", s.draft]] as const).map(([key, text]) => (
                      <button key={key} className={mode === key ? chipOn : chipOff} onClick={() => setMode(key)}>{text}</button>
                    ))}
                  </div>
                  {mode === "schedule" && (
                    <input type="datetime-local" className={input + " mt-2"} value={scheduleAt} onChange={(e) => setScheduleAt(e.target.value)} />
                  )}
                </div>
                <p className="rounded-xl border border-slate-800 bg-[#0d1424] px-4 py-3 text-xs leading-relaxed text-slate-400">{s.compliance}</p>
                <div className="flex flex-wrap gap-2">
                  <button className={goldBtn} disabled={submitDisabled({ busy, dirty: !!templateId,
                    valid: !!template && (mode !== "schedule" || (!!scheduleAt && new Date(scheduleAt).getTime() > Date.now())) })}
                    onClick={() => mode === "draft" ? createCampaign("draft") : setConfirmOpen(true)}>
                    {mode === "draft" ? s.saveDraft : s.previewConfirm}
                  </button>
                  {mode !== "draft" && (
                    <button className={ghostBtn} disabled={submitDisabled({ busy, dirty: !!templateId, valid: !!template })}
                      onClick={() => createCampaign("draft")}>{s.saveDraft}</button>
                  )}
                </div>
              </div>
            </div>

            <div className="space-y-4">
              <div className="mx-auto w-[270px] rounded-[28px] border border-slate-700 bg-[#0b141a] p-3 shadow-card">
                <div className="rounded-[20px] bg-[#111b21] p-3">
                  <div className="flex items-center gap-2 border-b border-slate-800 pb-2">
                    <div className="grid h-8 w-8 place-items-center rounded-full bg-emerald-700 text-sm font-bold text-white">A</div>
                    <div><div className="text-sm font-bold text-slate-100">{s.yourBusiness}</div>
                      <div className="text-[11px] text-slate-400">{s.online}</div></div>
                  </div>
                  <div className="mt-3 whitespace-pre-wrap rounded-xl rounded-tl-sm bg-[#202c33] p-3 text-sm leading-relaxed text-slate-100">
                    {previewText}
                    <div className="mt-1 text-right text-[11px] text-slate-400">10:00 ✓✓</div>
                  </div>
                  {template?.buttons && template.buttons.split("\n").filter(Boolean).map((button: string) => (
                    <div key={button} className="mt-1 rounded-lg bg-[#202c33] py-2 text-center text-sm font-semibold text-sky-300">{button}</div>
                  ))}
                </div>
              </div>
              <div className={card}>
                <h3 className="font-bold text-ivory">{s.costEstimate}</h3>
                <div className="mt-2 space-y-2 text-sm">
                  <div className="flex justify-between border-b border-dashed border-slate-800 pb-2"><span className="text-slate-400">{s.recipients}</span><b className="text-ivory">{preview?.recipients ?? "—"}</b></div>
                  <div className="flex justify-between border-b border-dashed border-slate-800 pb-2"><span className="text-slate-400">{s.category}</span><b className="text-ivory">{preview?.category || template?.category || "—"}</b></div>
                  <div className="flex justify-between border-b border-dashed border-slate-800 pb-2"><span className="text-slate-400">{s.feePer}</span><b className="text-ivory">{preview ? rm(preview.rateRm) : "—"}</b></div>
                  <div className="flex justify-between border-b border-dashed border-slate-800 pb-2"><span className="text-slate-400">{s.inside24h}</span><b className="text-ivory">{preview?.inside24h ?? "—"}</b></div>
                  <div className="flex justify-between border-b border-dashed border-slate-800 pb-2"><span className="text-slate-400">{s.outside24h}</span><b className="text-ivory">{preview?.outside24h ?? "—"}</b></div>
                  {(preview?.dripSteps ?? 0) > 0 && (
                    <div className="flex justify-between border-b border-dashed border-slate-800 pb-2"><span className="text-slate-400">{s.firstSend}</span><b className="text-ivory">{rm(preview?.firstSendCostRm)}</b></div>
                  )}
                  <div className="flex justify-between text-base"><span className="text-slate-300">{(preview?.dripSteps ?? 0) > 0 ? s.totalAllSteps : s.estTotal}</span><b className="text-amber-200">{preview ? rm(preview.estimatedCostRm) : "—"}</b></div>
                </div>
                <p className="mt-2 text-xs text-slate-500">{s.windowNote}</p>
                <p className="mt-1 text-xs text-slate-500">{s.costNote}</p>
                {preview?.duplicateWarning && <p className="mt-2 text-xs text-amber-200">{s.duplicateWarn}: {preview.duplicateWarning}</p>}
              </div>
            </div>
          </div>
          </div>
        </div>
      )}
      {data && tab === "automations" && (
        <>
          {((data.birthday && !data.birthday.templateApproved)
            || ["no_show", "abandoned", "review"].some((k) => data.recovery?.[k] && !data.recovery[k].templateApproved)) && (
            <p className="rounded-xl border border-amber-500/40 bg-amber-950/40 px-4 py-3 text-sm text-amber-200">{s.recNotApproved}</p>
          )}
          <div className="grid gap-3 sm:grid-cols-2">
            <div className={card}>
              <div className="flex items-start justify-between gap-2">
                <b className="text-ivory">{s.birthdayTitle}</b>
                <span className={statusPill(bday.enabled ? "APPROVED" : "DRAFT")}>{bday.enabled ? s.recEnable : "Off"}</span>
              </div>
              <p className="mt-1 text-xs text-slate-400">{bday.templateName} · {data.birthday?.dueNextRun ?? 0} {s.birthdayDue} · {data.birthday?.contactsWithBirthday ?? 0} {s.birthdayWith}</p>
              <button type="button" className={ghostBtn + " mt-3"} onClick={() => setAutoEdit("birthday")}>{(s as any).edit || "Edit"}</button>
            </div>
            {([["no_show", s.recNoShow], ["abandoned", s.recAbandoned], ["review", s.recReview]] as const).map(([kind, title]) => (
              <div key={kind} className={card}>
                <div className="flex items-start justify-between gap-2">
                  <b className="text-ivory">{title}</b>
                  <span className={statusPill(rec[kind].enabled ? "APPROVED" : "DRAFT")}>{rec[kind].enabled ? s.recEnable : "Off"}</span>
                </div>
                <p className="mt-1 text-xs text-slate-400">{rec[kind].templateName} · {rec[kind].delayHours}h · {s.recResults}: {data.recovery?.results?.[kind]?.sent ?? 0} {s.recSent} · {data.recovery?.results?.[kind]?.booked ?? 0} {s.recBooked}</p>
                <button type="button" className={ghostBtn + " mt-3"} onClick={() => setAutoEdit(kind)}>{(s as any).edit || "Edit"}</button>
              </div>
            ))}
          </div>
          <div className={card}>
            <h3 className="mt-4 text-sm font-bold text-ivory">{s.recHistory}</h3>
            {(!data.recovery?.history || data.recovery.history.length === 0) ? (
              <p className="mt-1 text-sm text-slate-400">{s.recNoHistory}</p>
            ) : (
              <div className="mt-2 overflow-x-auto">
                <table className="w-full text-left text-sm text-slate-300">
                  <thead><tr className="text-xs uppercase tracking-wide text-amber-200/80">
                    <th className="px-3 py-2">{s.recCustomer}</th><th className="px-3 py-2">{s.recKind}</th>
                    <th className="px-3 py-2">{s.recStatus}</th><th className="px-3 py-2">{s.recResult}</th>
                    <th className="px-3 py-2">{s.recWhen}</th>
                  </tr></thead>
                  <tbody>
                    {data.recovery.history.map((h: any) => (
                      <tr key={h.id} className="border-t border-slate-800">
                        <td className="px-3 py-2">{h.customerName || "—"}</td>
                        <td className="px-3 py-2">{h.kind === "no_show" ? s.recNoShow : h.kind === "abandoned" ? s.recAbandoned : s.recReview}</td>
                        <td className="px-3 py-2"><span className={statusPill(h.status)}>{h.status}</span>
                          {h.error ? <span className="block text-xs text-rose-300">{h.error}</span> : null}</td>
                        <td className="px-3 py-2">{h.result || "—"}</td>
                        <td className="px-3 py-2">{fmtDate(h.sentAt || h.createdAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
      {data && tab === "automations" && autoEdit === "birthday" && (
        <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setAutoEdit(null)}>
          <div className="mt-8 w-full max-w-2xl" role="dialog" aria-modal="true" aria-label={s.birthdayTitle} onClick={(e) => e.stopPropagation()}>
            <div className="mb-2 flex justify-end">
              <button type="button" className="rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label={s.close} onClick={() => setAutoEdit(null)}>×</button>
            </div>
          <div className={card}>
            <h2 className="text-lg font-bold text-ivory">{s.birthdayTitle}</h2>
            <p className="mt-1 text-sm text-slate-400">{s.birthdaySub}</p>
            <div className="mt-3 grid gap-3 md:grid-cols-2">
              <label className="flex items-center gap-2 text-sm text-slate-200">
                <input type="checkbox" checked={!!bday.enabled} onChange={(e) => setBday({ ...bday, enabled: e.target.checked })} /> {s.birthdayEnable}
              </label>
              <div><span className={label}>{s.birthdayTemplate}</span>
                <select className={input} value={bday.templateName} onChange={(e) => setBday({ ...bday, templateName: e.target.value })}>
                  <option value="birthday_treat">birthday_treat</option>
                  {templates.filter((t: any) => t.name !== "birthday_treat").map((t: any) => (
                    <option key={t.id} value={t.name}>{t.name} · {t.language} · {t.status}</option>
                  ))}
                </select></div>
              <div><span className={label}>{s.birthdayTreat}</span>
                <input className={input} value={bday.treat} placeholder={s.birthdayTreatPh}
                  onChange={(e) => setBday({ ...bday, treat: e.target.value })} /></div>
              <div><span className={label}>{s.birthdayDays}</span>
                <input className={input} type="number" min={0} max={30} value={bday.daysBefore}
                  onChange={(e) => setBday({ ...bday, daysBefore: Number(e.target.value) })} /></div>
            </div>
            <p className="mt-3 rounded-xl border border-slate-800 bg-[#0d1424] px-3 py-2 text-sm text-slate-300">
              {s.birthdayPreview}: Happy birthday, Aisha! … {bday.treat || "a birthday treat"} · {data.birthday?.dueNextRun ?? 0} {s.birthdayDue} · {data.birthday?.contactsWithBirthday ?? 0} {s.birthdayWith}
              {data.birthday?.lastRunAt ? " · " + s.birthdayLast + " " + fmtDate(data.birthday.lastRunAt) + " · " + (data.birthday.lastSentCount ?? 0) + " " + s.birthdaySent : ""}
            </p>
            {data.birthday?.lastError && <p className="mt-1 text-sm text-rose-300">{data.birthday.lastError}</p>}
            <div className="mt-3 flex flex-wrap gap-2">
              <button className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty(bdaySaved, bday), valid: true })}
                onClick={() => run(() => api("/api/campaigns/" + company + "/birthday", {
                  method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify(bday)
                }), s.birthdaySaved).then((r: any) => { if (r) setAutoEdit(null); })}>{s.save}</button>
              <button className={ghostBtn} disabled={busy}
                onClick={async () => {
                  const result = await run(() => api("/api/campaigns/" + company + "/birthday/run", { method: "POST" }), s.birthdayTitle);
                  if (result) setNote(s.birthdaySent + ": " + (result.sent ?? 0) + (result.error ? " · " + result.error : ""));
                }}>{s.birthdayRunNow}</button>
            </div>
          </div>
          </div>
        </div>
      )}
      {data && tab === "automations" && autoEdit && autoEdit !== "birthday" && (
        <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setAutoEdit(null)}>
          <div className="mt-8 w-full max-w-2xl" role="dialog" aria-modal="true" aria-label={s.recoveryTitle} onClick={(e) => e.stopPropagation()}>
            <div className="mb-2 flex justify-end">
              <button type="button" className="rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label={s.close} onClick={() => setAutoEdit(null)}>×</button>
            </div>
          <div className={card}>
            <h2 className="text-lg font-bold text-ivory">{s.recoveryTitle}</h2>
            <p className="mt-1 text-sm text-slate-400">{s.recoverySub}</p>
            <div className="mt-3 grid gap-3">
              {([["no_show", s.recNoShow, s.recNoShowSub], ["abandoned", s.recAbandoned, s.recAbandonedSub],
                 ["review", s.recReview, s.recReviewSub]] as const).filter(([kind]) => kind === autoEdit).map(([kind, title, sub]) => (
                <div key={kind} className="rounded-xl border border-slate-800 bg-[#0d1424] p-3">
                  <b className="text-sm text-ivory">{title}</b>
                  <p className="mt-1 text-xs text-slate-400">{sub}</p>
                  <label className="mt-2 flex items-center gap-2 text-sm text-slate-200">
                    <input type="checkbox" checked={!!rec[kind].enabled}
                      onChange={(e) => setRec({ ...rec, [kind]: { ...rec[kind], enabled: e.target.checked } })} /> {s.recEnable}
                  </label>
                  <div className="mt-2 grid grid-cols-2 gap-2">
                    <div><span className={label}>{s.recDelay}</span>
                      <input className={input} type="number" min={0} max={720} value={rec[kind].delayHours}
                        onChange={(e) => setRec({ ...rec, [kind]: { ...rec[kind], delayHours: Number(e.target.value) } })} /></div>
                    <div><span className={label}>{s.recCap}</span>
                      <input className={input} type="number" min={1} max={500} value={rec[kind].dailyCap}
                        onChange={(e) => setRec({ ...rec, [kind]: { ...rec[kind], dailyCap: Number(e.target.value) } })} /></div>
                  </div>
                  <div className="mt-2"><span className={label}>{s.recTemplate}</span>
                    <select className={input} value={rec[kind].templateName}
                      onChange={(e) => setRec({ ...rec, [kind]: { ...rec[kind], templateName: e.target.value } })}>
                      <option value={recDefault[kind].templateName}>{recDefault[kind].templateName}</option>
                      {templates.filter((t: any) => t.name !== recDefault[kind].templateName).map((t: any) => (
                        <option key={t.id} value={t.name}>{t.name} · {t.language} · {t.status}</option>
                      ))}
                    </select></div>
                  <p className="mt-2 text-xs text-slate-400">{s.recResults}: {data.recovery?.results?.[kind]?.sent ?? 0} {s.recSent}
                    {" · "}{data.recovery?.results?.[kind]?.replied ?? 0} {s.recReplied}
                    {" · "}{data.recovery?.results?.[kind]?.booked ?? 0} {s.recBooked}
                    {" · "}{data.recovery?.results?.[kind]?.completed ?? 0} {s.recCompleted}
                    {" · "}{data.recovery?.results?.[kind]?.stopped ?? 0} {s.recStopped}
                    {" · "}{data.recovery?.results?.[kind]?.failed ?? 0} {s.recFailed}</p>
                </div>
              ))}
            </div>
            {autoEdit === "review" && (<div className="mt-3"><span className={label}>{s.recReviewUrl}</span>
              <input className={input} value={rec.reviewUrl} placeholder="https://g.page/r/…/review"
                onChange={(e) => setRec({ ...rec, reviewUrl: e.target.value })} /></div>)}
            {data.recovery?.lastRunAt && (
              <p className="mt-2 text-xs text-slate-400">{s.recLastRun}: {fmtDate(data.recovery.lastRunAt)}</p>
            )}
            {data.recovery?.lastError && <p className="mt-1 text-sm text-rose-300">{data.recovery.lastError}</p>}
            <div className="mt-3 flex flex-wrap gap-2">
              <button className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty(recSavedState, rec), valid: true })}
                onClick={() => run(() => api("/api/campaigns/" + company + "/recovery", {
                  method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify(rec)
                }), s.recSaved).then((r: any) => { if (r) setAutoEdit(null); })}>{s.save}</button>
              <button className={ghostBtn} disabled={busy}
                onClick={async () => {
                  const result = await run(() => api("/api/campaigns/" + company + "/recovery/run", { method: "POST" }), s.recoveryTitle);
                  if (result) setNote(s.recSent + ": " + (result.sent ?? 0)
                    + " · " + s.recStopped + ": " + (result.stopped ?? 0)
                    + (result.error ? " · " + result.error : ""));
                }}>{s.recRunNow}</button>
            </div>
          </div>
          </div>
        </div>
      )}

      {data && tab === "templates" && (
        <div className="grid items-start gap-5 lg:grid-cols-2">
          <div className={card}>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-lg font-bold text-ivory">{s.templatesTitle}</h2>
              <button className={goldBtn} disabled={busy} onClick={() => run(() => api("/api/campaigns/" + company + "/templates/sync", { method: "POST" }), s.synced)}>{s.sync}</button>
            </div>
            <p className="mt-1 text-sm text-slate-400">{s.templatesSub}</p>
            <div className="mt-3 rounded-xl border border-[rgba(216,180,106,.35)] bg-[#171204] p-3">
              <p className="text-sm text-amber-100">{s.startersSub}</p>
              <p className="mt-1 text-xs text-slate-400">{s.startersGuide}</p>
              <button className={goldBtn + " mt-3"} disabled={busy} onClick={async () => {
                const result = await run(() => api("/api/campaigns/" + company + "/templates/starters", { method: "POST" }), s.startersDone);
                if (result?.starterResult) setStarterResult(result.starterResult);
              }}>{busy ? "…" : s.starters}</button>
              {starterResult?.results && (
                <div className="mt-3 space-y-1 text-xs text-slate-300">
                  {starterResult.results.map((r: any, i: number) => (
                    <div key={i}><b className="text-ivory">{r.name}</b> · {r.language} · <span className={statusPill(r.status)}>{r.status}</span> {r.note || ""}</div>
                  ))}
                </div>
              )}
            </div>
            <div className="mt-4">
              <span className={label}>{s.waba}</span>
              <div className="flex gap-2">
                <input className={input} value={wabaId} onChange={(e) => setWabaId(e.target.value)} placeholder="1234567890" />
                <button className={ghostBtn} disabled={submitDisabled({ busy, dirty: isDirty(wabaSaved, wabaId), valid: /^\d+$/.test(wabaId.trim()) })}
                  onClick={() => run(() => api("/api/campaigns/" + company + "/settings", {
                  method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ wabaId })
                }), s.save)}>{s.save}</button>
              </div>
              <p className="mt-1 text-xs text-slate-500">{s.wabaHint}</p>
            </div>
            <div className="mt-4 space-y-2">
              {templates.length === 0 && <p className="text-sm text-slate-500">{s.noTemplates} {s.startersGuide}</p>}
              {templates.map((t: any) => (
                <div key={t.id} className="rounded-xl border border-slate-800 bg-[#0d1424] p-3">
                  <b className="text-sm text-ivory">{t.name}</b>{" "}
                  <span className={statusPill("PENDING")}>{t.category}</span>{" "}
                  <span className={statusPill(t.status)}>{t.status}</span>{" "}
                  <span className="text-xs text-slate-500">{t.language} · {rm(t.rateRm)}/msg</span>
                  <p className="mt-1 whitespace-pre-wrap text-xs text-slate-400">{t.bodyText}</p>
                  {t.rejectionReason && t.rejectionReason !== "NONE" && <p className="mt-1 text-xs text-rose-300">{t.rejectionReason}</p>}
                  {t.status !== "APPROVED" && (
                    <button className="mt-2 text-xs font-semibold text-rose-300" disabled={busy}
                      onClick={() => run(() => api("/api/campaigns/" + company + "/templates/" + t.id, { method: "DELETE" }), s.deleteBtn)}>{s.deleteBtn}</button>
                  )}
                </div>
              ))}
            </div>
          </div>
          <div className={card}>
            <h2 className="text-lg font-bold text-ivory">{s.createTemplate}</h2>
            <div className="mt-3 space-y-3">
              <div><span className={label}>{s.tplName}</span>
                <input className={input} value={tplForm.name} onChange={(e) => setTplForm({ ...tplForm, name: e.target.value })} placeholder="promo_august" /></div>
              <div className="grid grid-cols-2 gap-3">
                <div><span className={label}>{s.tplLang}</span>
                  <select className={input} value={tplForm.language} onChange={(e) => setTplForm({ ...tplForm, language: e.target.value })}>
                    <option value="en">English</option><option value="ms">Bahasa Malaysia</option><option value="zh_CN">中文</option>
                  </select></div>
                <div><span className={label}>{s.tplCategory}</span>
                  <select className={input} value={tplForm.category} onChange={(e) => setTplForm({ ...tplForm, category: e.target.value })}>
                    <option value="MARKETING">Marketing</option><option value="UTILITY">Utility</option><option value="AUTHENTICATION">Authentication</option>
                  </select></div>
              </div>
              <div><span className={label}>{s.tplBody}</span>
                <textarea className={input} rows={4} value={tplForm.bodyText} onChange={(e) => setTplForm({ ...tplForm, bodyText: e.target.value })}
                  placeholder={"Hi {{1}}, our {{2}} is on now. Reply BOOK and our team will confirm your slot."} /></div>
              <div><span className={label}>{s.tplButtons}</span>
                <textarea className={input} rows={2} value={tplForm.buttons} onChange={(e) => setTplForm({ ...tplForm, buttons: e.target.value })} placeholder={"Book now\nView treatments"} /></div>
              <button className={goldBtn} disabled={submitDisabled({ busy,
                  dirty: isDirty({ name: "", language: "en", category: "MARKETING", bodyText: "", buttons: "" }, tplForm),
                  valid: /^[a-z0-9_]+$/.test(tplForm.name.trim()) && !!tplForm.bodyText.trim() })}
                onClick={async () => {
                const result = await run(() => api("/api/campaigns/" + company + "/templates", {
                  method: "POST", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ ...tplForm, buttons: tplForm.buttons.split("\n").filter(Boolean) })
                }), s.templateNote);
                if (result?.note) setNote(result.note);
              }}>{s.submitTemplate}</button>
            </div>
          </div>
        </div>
      )}

      {data && tab === "audience" && (
        <div className={card}>
          <h2 className="text-lg font-bold text-ivory">{s.audienceTitle}</h2>
          <p className="mt-1 text-sm text-slate-400">{s.audienceSub}</p>
          <div className="mt-3 flex flex-wrap gap-2 text-sm">
            <span className={statusPill("APPROVED")}>{s.optedIn}: {presets.optedIn ?? 0}</span>
            <span className={statusPill("REJECTED")}>{s.optedOut}: {presets.optedOut ?? 0}</span>
            <span className={statusPill("DRAFT")}>{s.unknown}: {presets.optInUnknown ?? 0}</span>
          </div>
          <div className="mt-4 grid gap-3 md:grid-cols-4">
            <div><span className={label}>{s.channel}</span>
              <select className={input} value={audFilter.channel} onChange={(e) => setAudFilter({ ...audFilter, channel: e.target.value })}>
                <option value="any">{s.any}</option><option value="whatsapp">WhatsApp</option>
                <option value="facebook">Facebook</option><option value="instagram">Instagram</option>
              </select></div>
            <div><span className={label}>{s.stage}</span>
              <select className={input} value={audFilter.stage} onChange={(e) => setAudFilter({ ...audFilter, stage: e.target.value })}>
                <option value="any">{s.any}</option>
                {["NEW", "ENGAGED", "INTERESTED", "BOOKING_REQUESTED", "BOOKED", "CONVERTED", "LOST"].map((stage) => <option key={stage} value={stage}>{stage}</option>)}
              </select></div>
            <div><span className={label}>{s.tag}</span>
              <input className={input} value={audFilter.tag} onChange={(e) => setAudFilter({ ...audFilter, tag: e.target.value })} /></div>
            <div><span className={label}>{s.optInFilter}</span>
              <select className={input} value={audFilter.optIn} onChange={(e) => setAudFilter({ ...audFilter, optIn: e.target.value })}>
                <option value="any">{s.any}</option><option value="opted_in">{s.optedIn}</option>
                <option value="opted_out">{s.optedOut}</option><option value="unknown">{s.unknown}</option>
              </select></div>
            <div><span className={label}>{s.lastInteraction}</span>
              <select className={input} value={audFilter.lastInteraction} onChange={(e) => setAudFilter({ ...audFilter, lastInteraction: e.target.value })}>
                <option value="any">{s.any}</option><option value="within_24h">{s.within24h}</option>
                <option value="within_7d">{s.within7d}</option><option value="within_30d">{s.within30d}</option>
                <option value="over_30d">{s.over30d}</option><option value="never">{s.never}</option>
              </select></div>
            <div><span className={label}>{s.bookingStatus}</span>
              <select className={input} value={audFilter.bookingStatus} onChange={(e) => setAudFilter({ ...audFilter, bookingStatus: e.target.value })}>
                <option value="any">{s.any}</option><option value="none">{s.bookingNone}</option>
                <option value="pending">{s.bookingPending}</option><option value="confirmed">{s.bookingConfirmedOpt}</option>
                <option value="completed">{s.bookingCompleted}</option><option value="cancelled">{s.bookingCancelled}</option>
                <option value="no_show">{s.bookingNoShow}</option>
              </select></div>
          </div>
          <div className="mt-4 flex flex-wrap items-center gap-3 rounded-xl border border-slate-800 bg-[#0d1424] p-3">
            <label className="flex items-center gap-2 text-sm text-slate-300">
              <input type="checkbox" checked={attest} onChange={(e) => setAttest(e.target.checked)} /> {s.attest}
            </label>
            <button className={goldBtn} disabled={busy || !attest} onClick={async () => {
              const result = await run(() => api("/api/campaigns/" + company + "/audience/opt-in-bulk", {
                method: "POST", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ optIn: true, consentAttested: true, segment: { ...audFilter, optIn: "any" } })
              }), s.optInUpdated);
              if (result) setNote((result.changed ?? 0) + " " + s.bulkDone);
              loadAudience().catch(() => undefined);
            }}>{s.bulkOptIn}</button>
          </div>
          {audienceLoading && contacts.length === 0
            ? <SkeletonRows count={4} className="mt-4" />
            : (
          <div className="mt-4 overflow-x-auto">
            <table className="w-full min-w-[760px] text-left text-sm">
              <thead><tr className="border-y border-slate-800 text-xs text-slate-400">
                <th className="px-3 py-2">{s.contact}</th><th className="px-3 py-2">{s.phone}</th>
                <th className="px-3 py-2">{s.channel}</th><th className="px-3 py-2">{s.stage}</th>
                <th className="px-3 py-2">{s.tag}</th><th className="px-3 py-2">{s.optInFilter}</th>
                <th className="px-3 py-2">{s.birthdayCol}</th><th className="px-3 py-2">{s.lastMessage}</th>
              </tr></thead>
              <tbody>
                {contacts.map((c: any) => (
                  <tr key={c.id} className="border-b border-slate-800">
                    <td className="px-3 py-2 font-medium text-ivory">{c.name || "—"}</td>
                    <td className="px-3 py-2 text-slate-300">{c.phone || "—"}</td>
                    <td className="px-3 py-2 text-slate-300">{c.channel || "—"}</td>
                    <td className="px-3 py-2 text-slate-300">{c.stage || "—"}</td>
                    <td className="px-3 py-2 text-slate-400">{c.tags || "—"}</td>
                    <td className="px-3 py-2">
                      <button disabled={busy} className={statusPill(c.optIn === true ? "APPROVED" : c.optIn === false ? "REJECTED" : "DRAFT")}
                        onClick={async () => {
                          await run(() => api("/api/campaigns/" + company + "/audience/" + c.id + "/opt-in", {
                            method: "PATCH", headers: { "Content-Type": "application/json" },
                            body: JSON.stringify({ optIn: c.optIn !== true })
                          }), s.optInUpdated);
                          loadAudience().catch(() => undefined);
                        }}>
                        {c.optIn === true ? s.optedIn : c.optIn === false ? s.optedOut : s.unknown}
                      </button>
                      {c.optInAt && <span className="block text-[11px] text-slate-500">{c.optInSource || ""} · {fmtDate(c.optInAt)}</span>}
                      <button type="button" className="text-[11px] font-semibold text-amber-200 underline"
                        onClick={async () => {
                          if (historyFor?.id === c.id) { setHistoryFor(null); return; }
                          try {
                            const result = await api("/api/campaigns/" + company + "/audience/" + c.id + "/opt-in-history");
                            setHistoryFor({ id: c.id, name: c.name, rows: result.history || [] });
                          } catch (e: any) { setError(e.message || "Failed"); }
                        }}>{s.optHistory}</button>
                    </td>
                    <td className="px-3 py-2">
                      <span className="flex items-center gap-1">
                        <input type="date" className="rounded border border-slate-700 bg-[#0d1424] px-2 py-1 text-xs text-slate-100"
                          defaultValue={c.birthday || ""} id={"bday-" + c.id} />
                        <button disabled={busy} className="text-xs font-semibold text-amber-200"
                          onClick={async () => {
                            const el = document.getElementById("bday-" + c.id) as HTMLInputElement | null;
                            await run(() => api("/api/campaigns/" + company + "/audience/" + c.id + "/birthday", {
                              method: "PATCH", headers: { "Content-Type": "application/json" },
                              body: JSON.stringify({ birthday: el?.value || "" })
                            }), s.birthdaySaved);
                            loadAudience().catch(() => undefined);
                          }}>{s.birthdaySave}</button>
                      </span>
                    </td>
                    <td className="px-3 py-2 text-slate-500">{fmtDate(c.lastMessageAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
            )}
          {historyFor && (
            <div className="mt-3 rounded-xl border border-slate-800 bg-[#0d1424] p-3 text-sm">
              <b className="text-ivory">{s.optHistory} · {historyFor.name || ""}</b>
              {historyFor.rows.length === 0 && <p className="mt-1 text-slate-500">{s.noHistory}</p>}
              {historyFor.rows.map((r: any, i: number) => (
                <div key={i} className="mt-1 flex flex-wrap gap-2 text-slate-300">
                  <span className={statusPill(r.optIn ? "APPROVED" : "REJECTED")}>{r.optIn ? s.optedIn : s.optedOut}</span>
                  <span>{s.optSource}: {r.source || "—"}{r.actor ? " · " + r.actor : ""}</span>
                  <span className="text-slate-500">{fmtDate(r.at)}</span>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {confirmOpen && (
        <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setConfirmOpen(false)}>
          <div className="mt-10 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift" role="dialog" aria-label={s.confirmTitle} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <h2 className="text-lg font-bold text-ivory">{s.confirmTitle}</h2>
              <button type="button" className="rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label={s.close} onClick={() => setConfirmOpen(false)}>×</button>
            </div>
            <div className="mt-3 space-y-2 text-sm">
              <div className="flex justify-between"><span className="text-slate-400">{s.name}</span><b className="text-ivory">{name || promo?.title || template?.name}</b></div>
              {promo && <div className="flex justify-between"><span className="text-slate-400">{s.linkedPromo}</span><b className="text-ivory">{promo.title}</b></div>}
              <div className="flex justify-between"><span className="text-slate-400">{s.template}</span><b className="text-ivory">{template?.name} · {template?.category} · {template?.status}</b></div>
              <div className="flex justify-between"><span className="text-slate-400">{s.recipients}</span><b className="text-ivory">{preview?.recipients ?? "—"}</b></div>
              <div className="flex justify-between"><span className="text-slate-400">{s.excluded}</span>
                <span className="text-right text-slate-300">{preview?.excludedOptOut ?? 0} {s.exclOptOut} · {preview?.excludedUnknown ?? 0} {s.exclUnknown} · {preview?.excludedNoPhone ?? 0} {s.exclNoPhone} · {preview?.excludedDuplicate ?? 0} {s.exclDup}</span></div>
              <div className="flex justify-between"><span className="text-slate-400">{s.inside24h} / {s.outside24h}</span><b className="text-ivory">{preview?.inside24h ?? "—"} / {preview?.outside24h ?? "—"}</b></div>
              {(preview?.dripSteps ?? 0) > 0 && (
                <div className="flex justify-between"><span className="text-slate-400">{s.dripTitle}</span><b className="text-ivory">{preview.dripSteps} {s.stepsCount}</b></div>
              )}
              <div className="flex justify-between"><span className="text-slate-400">{s.feePer}</span><b className="text-ivory">{preview ? rm(preview.rateRm) : "—"}</b></div>
              <div className="flex justify-between text-base"><span className="text-slate-300">{(preview?.dripSteps ?? 0) > 0 ? s.totalAllSteps : s.estTotal}</span><b className="text-amber-200">{preview ? rm(preview.estimatedCostRm) : "—"}</b></div>
              {mode === "schedule" && <div className="flex justify-between"><span className="text-slate-400">{s.scheduledFor}</span><b className="text-ivory">{scheduleAt ? fmtDate(new Date(scheduleAt).toISOString()) : "—"}</b></div>}
            </div>
            {preview?.duplicateWarning && <p className="mt-3 rounded-xl border border-amber-500/40 bg-amber-950/40 px-3 py-2 text-xs text-amber-200">{s.duplicateWarn}: {preview.duplicateWarning}</p>}
            {template && template.status !== "APPROVED" && <p className="mt-3 text-sm text-amber-200">{s.notApproved}</p>}
            <p className="mt-3 text-xs text-slate-500">{s.windowNote}</p>
            <p className="mt-1 text-xs text-slate-500">{s.costNote}</p>
            <label className="mt-3 flex items-start gap-2 rounded-xl border border-[rgba(216,180,106,.35)] bg-[#171204] px-3 py-2 text-sm text-amber-100">
              <input type="checkbox" className="mt-0.5" checked={ownerTick} onChange={(e) => setOwnerTick(e.target.checked)} />
              <span>{s.ownerConfirm}</span>
            </label>
            <div className="mt-4 flex flex-wrap gap-2">
              <button className={goldBtn} disabled={busy || !ownerTick || !preview?.recipients || template?.status !== "APPROVED"}
                onClick={() => createCampaign(mode)}>{mode === "schedule" ? s.confirmSchedule : s.confirmSend}</button>
              <button className={ghostBtn} disabled={busy} onClick={() => setConfirmOpen(false)}>{s.cancel}</button>
            </div>
          </div>
        </div>
      )}

      {detail && (
        <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setDetail(null)}>
          <div className="mt-8 w-full max-w-3xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift" role="dialog" aria-label={s.detail} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-lg font-bold text-ivory">{detail.name}</h2>
                <p className="text-xs text-slate-500">{detail.templateName} · {detail.category} · {detail.sentAt ? fmtDate(detail.sentAt) : detail.scheduledAt ? s.scheduledFor + " " + fmtDate(detail.scheduledAt) : ""}</p>
              </div>
              <span className={statusPill(detail.status)}>{detail.status}</span>
              <button type="button" className="rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label={s.close} onClick={() => setDetail(null)}>×</button>
            </div>
            {detail.promo && (
              <div className="mt-3 rounded-xl border border-[rgba(216,180,106,.35)] bg-[#171204] px-4 py-3 text-sm">
                <span className="text-xs font-bold uppercase tracking-wide text-amber-200/80">{s.linkedPromo}</span>
                <div className="font-bold text-ivory">{detail.promo.title}</div>
                <div className="text-slate-300">{detail.promo.details || ""}</div>
                <div className="text-xs text-slate-500">{detail.promo.category}{detail.promo.stampGoal ? " · " + detail.promo.stampGoal + " stamps" : ""}{detail.promo.endsOn ? " · → " + detail.promo.endsOn : ""}</div>
              </div>
            )}
            <div className="mt-4 grid grid-cols-3 gap-3 text-center md:grid-cols-6">
              {[[s.sent, detail.stats?.sent], [s.read, (detail.stats?.read ?? 0) + " (" + (detail.stats?.readRate ?? 0) + "%)"],
                [s.replies, detail.stats?.replied], [s.failed, detail.stats?.failed],
                [s.conversions, detail.stats?.conversions], [s.revenue, rm(detail.stats?.revenueRm)]].map(([k, v]) => (
                <div key={String(k)} className="rounded-xl border border-slate-800 bg-[#0d1424] p-3">
                  <b className="block text-ivory">{v ?? 0}</b>
                  <span className="text-[11px] uppercase text-slate-500">{k}</span>
                </div>
              ))}
            </div>
            <div className="mt-3 grid gap-2 text-sm text-slate-300 md:grid-cols-2">
              <div>{s.bookingsAfter}: <b className="text-ivory">{detail.attribution?.bookingsAfterSend ?? 0}</b> ({detail.attribution?.bookingsConfirmed ?? 0} {s.bookingsConfirmed})</div>
              <div>{s.stampCards}: <b className="text-ivory">{detail.attribution?.stampCards ?? 0}</b> · {detail.attribution?.stampRedeemedAfterSend ?? 0} {s.stampRedeemed}</div>
              <div>{s.costEstimate}: <b className="text-ivory">{rm(detail.estimatedCostRm)}</b></div>
              <div>{s.skipped}: <b className="text-ivory">{detail.stats?.skipped ?? 0}</b></div>
            </div>
            {detail.confirmedBy && <p className="mt-2 text-xs text-slate-500">{s.confirmedBy}: {detail.confirmedBy}{detail.confirmedAt ? " · " + fmtDate(detail.confirmedAt) : ""}</p>}
            {(detail.dripSteps || []).length > 0 && (
              <div className="mt-3 space-y-1 rounded-xl border border-slate-800 bg-[#0d1424] p-3 text-sm">
                <b className="text-ivory">{s.dripTitle}</b>
                {detail.dripSteps.map((step: any) => (
                  <div key={step.id} className="flex flex-wrap items-center gap-2 text-slate-300">
                    <span className="font-bold text-amber-200">{s.dripStep} {step.dripStep}</span>
                    <span>{step.templateName} · +{step.dripDelayDays}d</span>
                    <span className={statusPill(step.status)}>{step.status}</span>
                    <span className="text-slate-500">{step.sentAt ? fmtDate(step.sentAt) : step.scheduledAt ? s.scheduledFor + " " + fmtDate(step.scheduledAt) : ""}</span>
                    <span className="text-slate-500">{rm(step.estimatedCostRm)}</span>
                  </div>
                ))}
              </div>
            )}
            {detail.lastError && <p className="mt-2 text-sm text-rose-300">{detail.lastError}</p>}
            <div className="mt-4 flex flex-wrap items-end gap-2">
              <div>
                <span className={label}>{s.manualRevenue}</span>
                <input className={input} type="number" min="0" step="0.01" value={manualRevenue} onChange={(e) => setManualRevenue(e.target.value)} />
              </div>
              <button className={ghostBtn} disabled={submitDisabled({ busy,
                  dirty: isDirty(detail.manualRevenueRm != null ? String(detail.manualRevenueRm) : "", manualRevenue),
                  valid: manualRevenue === "" || Number(manualRevenue) >= 0 })}
                onClick={async () => {
                const updated = await run(() => api("/api/campaigns/" + company + "/" + detail.id, {
                  method: "PATCH", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ manualRevenueRm: manualRevenue === "" ? null : Number(manualRevenue) })
                }), s.save);
                if (updated) setDetail(updated);
              }}>{s.save}</button>
              {(detail.status === "DRAFT" || detail.status === "SCHEDULED") && (
                <>
                  <label className="flex max-w-md items-start gap-2 text-xs text-amber-100">
                    <input type="checkbox" className="mt-0.5" checked={detailTick} onChange={(e) => setDetailTick(e.target.checked)} />
                    <span>{s.ownerConfirm}</span>
                  </label>
                  <button className={goldBtn} disabled={busy || !detailTick} onClick={async () => {
                    const updated = await run(() => api("/api/campaigns/" + company + "/" + detail.id + "/send", {
                      method: "POST", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ ownerConfirmed: true })
                    }), s.campaignSent);
                    if (updated) { setDetail(updated); setDetailTick(false); }
                  }}>{s.sendNowBtn}</button>
                  <button className={ghostBtn} disabled={busy} onClick={async () => {
                    await run(() => api("/api/campaigns/" + company + "/" + detail.id + "/cancel", { method: "POST" }), s.cancelBtn);
                    setDetail(null);
                  }}>{s.cancelBtn}</button>
                </>
              )}
              {(detail.status === "DRAFT" || detail.status === "CANCELLED") && (
                <button className="text-sm font-semibold text-rose-300" disabled={busy} onClick={async () => {
                  await run(() => api("/api/campaigns/" + company + "/" + detail.id, { method: "DELETE" }), s.deleteBtn);
                  setDetail(null);
                }}>{s.deleteBtn}</button>
              )}
            </div>
            {(detail.recipients || []).length > 0 && (
              <div className="mt-4 max-h-72 overflow-auto">
                <h3 className="text-sm font-bold text-ivory">{s.recipientList} ({detail.recipientsTotal})</h3>
                <table className="mt-2 w-full min-w-[620px] text-left text-sm">
                  <thead><tr className="border-y border-slate-800 text-xs text-slate-400">
                    <th className="px-2 py-2">{s.contact}</th><th className="px-2 py-2">{s.status}</th>
                    <th className="px-2 py-2">{s.read}</th><th className="px-2 py-2">{s.replies}</th>
                    <th className="px-2 py-2">{s.markConverted}</th><th className="px-2 py-2">{s.revenueRm}</th>
                  </tr></thead>
                  <tbody>
                    {(detail.recipients || []).map((r: any) => (
                      <RecipientRow key={r.id} row={r} s={s} busy={busy} onSave={async (converted: boolean, revenue: string) => {
                        const updated = await run(() => api("/api/campaigns/" + company + "/" + detail.id + "/recipients/" + r.id + "/conversion", {
                          method: "POST", headers: { "Content-Type": "application/json" },
                          body: JSON.stringify({ converted, revenueRm: revenue === "" ? null : Number(revenue) })
                        }), s.save);
                        if (updated) setDetail(updated);
                      }} />
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

function RecipientRow({ row, s, busy, onSave }: { row: any; s: Record<string, string>; busy: boolean; onSave: (converted: boolean, revenue: string) => void }) {
  const [revenue, setRevenue] = useState(row.revenueRm != null ? String(row.revenueRm) : "");
  return (
    <tr className="border-b border-slate-800">
      <td className="px-2 py-2"><span className="font-medium text-ivory">{row.name || "—"}</span>
        <span className="block text-xs text-slate-500">{row.waUser}</span>
        {row.error && <span className="block text-xs text-rose-300">{row.error}</span>}</td>
      <td className="px-2 py-2"><span className={statusPill(row.status)}>{row.status}</span></td>
      <td className="px-2 py-2 text-slate-400">{fmtDate(row.readAt)}</td>
      <td className="px-2 py-2 text-slate-400">{fmtDate(row.repliedAt)}</td>
      <td className="px-2 py-2">
        <input type="checkbox" checked={!!row.convertedAt} disabled={busy}
          onChange={(e) => onSave(e.target.checked, revenue)} />
      </td>
      <td className="px-2 py-2">
        <div className="flex gap-1">
          <input className="w-24 rounded-lg border border-slate-700 bg-[#0d1424] px-2 py-1 text-sm text-slate-100"
            type="number" min="0" step="0.01" value={revenue} onChange={(e) => setRevenue(e.target.value)} />
          <button className="rounded bg-slate-800 px-2 py-1 text-xs text-slate-200 disabled:opacity-50"
            disabled={submitDisabled({ busy, dirty: isDirty(row.revenueRm != null ? String(row.revenueRm) : "", revenue),
              valid: revenue === "" || Number(revenue) >= 0 })}
            onClick={() => onSave(true, revenue)}>{s.save}</button>
        </div>
      </td>
    </tr>
  );
}
