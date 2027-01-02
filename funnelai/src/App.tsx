import { useEffect, useState } from "react";
import { isSiteSuperuser } from "./lib/access";
import { api } from "./lib/api";
import { colonyCode, colonyFromCheckout, colonyPlan } from "./lib/colony";
import { hoverActive, hoverSlate, hoverTealChip } from "./lib/hover";
import {
  MARKETING_OPEN_STORAGE_KEY,
  groupNavItems,
  initialMarketingOpen,
  isMarketingPage,
  canOpenOutsideServerPages,
  isTabVisibleOnFormFactor,
  isSuperuserPage,
  nav,
  type NavItem
} from "./lib/nav";
import type { Lang, Page } from "./lib/types";
import { isSetupComplete } from "./lib/onboarding";
import { useRememberedTab } from "./lib/tabMemory";
import { Analytics } from "./pages/AnalyticsPage";
import { Billing } from "./pages/BillingPage";
import { Child } from "./pages/ChatbotPage";
import { Crm } from "./pages/CrmPage";
import { Dashboard } from "./pages/DashboardPage";
import { EngineHub } from "./pages/EngineHubPage";
import { FunnelBuilder } from "./pages/FunnelPage";
import { Intake } from "./pages/IntakePage";
import { Knowledge } from "./pages/KnowledgePage";
import { Login } from "./pages/LoginPage";
import { MobilePage } from "./pages/MobilePage";
import { badgeLabel, currentMobileViewport, setAppBadge } from "./lib/pwa";
import { Marketplace } from "./pages/MarketplacePage";
import { ExpertApprovals } from "./pages/ExpertApprovalsPage";
import { ExpertPortal } from "./pages/ExpertPortalPage";
import { OnboardingPage } from "./pages/OnboardingPage";
import { PaymentsPage } from "./pages/PaymentsPage";
import { WalletPage } from "./pages/WalletPage";
import { WabaPage } from "./pages/WabaPage";
import { WidgetPage } from "./pages/WidgetPage";
import { SupportPage } from "./pages/SupportPage";
import { IntegrationsPage } from "./pages/IntegrationsPage";
import { PromoSchedulePage } from "./pages/PromoPage";
import { CalendarPage } from "./pages/CalendarPage";
import { CatalogPage } from "./pages/CatalogPage";
import { BranchesPage } from "./pages/BranchesPage";
import { CampaignsPage } from "./pages/CampaignsPage";
import { AdsPage } from "./pages/AdsPage";
import { Social } from "./pages/SocialPage";
import { LlmModels } from "./pages/LlmModelsPage";
import { ModelRoute } from "./pages/ModelRoutePage";
import { Telemetry } from "./pages/TelemetryPage";
import { UserConfig } from "./pages/UserConfigPage";
import { UserDetails } from "./pages/UserDetailsPage";

const copy: Record<Lang, Record<string, string>> = {
  en: {
    login: "Sign in",
    email: "Username",
    password: "Password",
    enter: "Sign in",
    hint: "Use the email and password stored for your company, or continue with the Google account that uses that email.",
    idleSignedOut: "You were signed out after a period of no use.",
    sample: "Sample: billing@demo-clinic.local / demo-clinic",
    dashboard: "Dashboard",
    mobile: "Mobile",
    onboarding: "Setup wizard",
    setupBannerTitle: "Finish setting up your business",
    setupBannerBody: "15-minute checklist: connect channels, import prices, set booking hours, test a DM, go live.",
    setupCompleteTitle: "Setup complete — you are live 🎉",
    setupCompleteBody: "Your setup is 100% complete, so the Setup wizard is hidden from the sidebar. Reopen it anytime from Settings & Billing.",
    setupReopen: "Reopen setup wizard",
    setupReopenHint: "Run the 6-step setup wizard again anytime — check channels, knowledge, calendar and go-live health.",
    setupDismiss: "Dismiss",
    setupNextStep: "Next: step",
    setupResume: "Resume setup",
    setupScore: "Setup score",
    engine: "AI Engine Hub",
    funnel: "Funnel Builder",
    social: "Social Publisher",
    child: "Chatbot",
    crm: "CRM & Integrations",
    intake: "WhatsApp questions",
    knowledge: "Train the bot",
    market: "Human Marketplace",
    expertApprovals: "Expert approvals",
    analytics: "Analytics & Reports",
    payments: "Payments",
    wallet: "Wallet",
    waba: "WhatsApp setup",
    widget: "Website widget",
    paymentHistory: "Payment history",
    paymentHistoryEmpty: "No payments for this customer yet.",
    paymentTotalPaid: "Total paid (net)",
    support: "Support & SLA",
    integrations: "Integrations",
    billing: "Settings & Billing",
    users: "User config",
    routing: "Model Route",
    routingHint: "Open an industry to edit Photo, Chinese, technical, and general model order — default and learned.",
    routingSaved: "Order saved.",
    routingSaveFailed: "Could not save the order.",
    models: "LLM models",
    modelsTitle: "LLM models",
    modelsChatTab: "Chat",
    modelsVideoTab: "Video",
    modelsVoiceTab: "Voice",
    videoModelsHint: "Pick the model id for each video engine. Leave default to keep the built-in choice.",
    videoModelsPriceNote: "Approx USD per second of output, as of",
    videoModelsSave: "Save video models",
    videoModelsSaved: "Video model ids saved.",
    voiceModelsHint: "Pick the speech model id for each voice engine. Leave default to keep the built-in choice.",
    voiceModelsPriceNote: "Audio pricing as of",
    voiceModelsSave: "Save voice models",
    voiceModelsSaved: "Voice model ids saved.",
    voiceJobs: "Voice jobs",
    voiceTitle: "Voice title",
    voicePrompt: "Script to speak",
    createVoice: "Save voice job",
    voiceNote: "Connect the platform voice key, assign Voice & audio, then create a speech job.",
    modelsHint: "Pick a chat model for each platform LLM. Leave as env default to keep the server setting.",
    modelsProvider: "Provider",
    modelsDbModel: "Database model",
    modelsPrice: "Price",
    modelsPerMillion: "/1M",
    modelsPriceUnknown: "see provider",
    modelsEnvPrice: "env",
    modelsUseEnv: "Env default",
    modelsPriceNote: "List prices are USD per 1M tokens (input / output), as of",
    modelsSavePriceHint: "Prices before save",
    modelsNoChanges: "No changes to save.",
    modelsEnv: "Env default",
    modelsEffective: "Effective",
    modelsSource: "Source",
    modelsSourceDb: "database",
    modelsSourceEnv: "env",
    modelsBlankEnv: "env default",
    modelsSave: "Save models",
    modelsSaved: "Model ids saved.",
    modelsSaveFailed: "Could not save model ids.",
    routingIndustry: "Industry",
    routingPhoto: "Photo",
    routingChinese: "Chinese",
    routingTechnical: "Technical questions",
    routingGeneral: "General questions",
    routingStatus: "Status",
    routingLastRearranged: "Last rearranged",
    routingLearning: "Learning",
    routingDefault: "Default",
    routingBack: "Industries",
    routingDefaultOrder: "Your default order",
    routingLearnedOrder: "Current learned order",
    routingBotUsesNow: "Bot uses this now",
    routingDefaultHint: "Drag models after you expand, then Save this card.",
    routingUnsaved: "Unsaved changes — click Save on this card.",
    routingLearningIdle: "Learning starts after enough rated replies per model.",
    routingLearningOn: "Learning is on — bot uses the learned order when a model has enough ratings.",
    routingLearningOff: "Still on your default order. Learning starts after enough staff ratings.",
    routingOpenIndustry: "Open an industry to edit Photo, Chinese, and question orders.",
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
    account: "Account",
    close: "Close",
    collapse: "Collapse sidebar",
    expand: "Expand sidebar",
    when: "Scheduled time",
    media: "Media URL",
    igMedia: "Instagram requires a media URL.",
    posts: "Posts",
    postDetail: "Post detail",
    postedAt: "Posted at",
    externalPostId: "External post id",
    whatsappCta: "WhatsApp link",
    createdAt: "Created",
    autoPost: "Auto-post",
    autoPostOff: "Auto-post is not live.",
    autoPostReady: "When live, antcore schedules one AI Facebook post on selected weekdays (Asia/Kuala_Lumpur). Uses the Page token from Facebook Connect.",
    turnOnAutoPost: "Turn on auto-post",
    turnOffAutoPost: "Turn off auto-post",
    autoPostHourLabel: "Post around",
    editAutoPostSettings: "Edit settings",
    autoPostContentLabel: "Describe the content",
    autoPostContentHint: "e.g. Promote our lunch set and new menu, warm friendly tone, in English and Chinese. Mention WhatsApp booking.",
    autoPostContentRequired: "Describe the content first, so the AI knows what to post.",
    autoPostTimeLabel: "Posting time",
    autoPostTimeRequired: "Set a posting time.",
    autoPostDaysLabel: "Weekdays",
    autoPostDaysRequired: "Choose at least one weekday.",
    autoPostConnectFirst: "Connect your Facebook Page first, then turn on auto-post.",
    selected: "Selected",
    cancel: "Cancel",
    posted: "posted",
    autoReply: "AI auto-reply",
    autoReplyOff: "Auto-reply is not connected.",
    autoReplyReady: "Pull Page comments and reply with the company AI. Comments auto-sync every 30 seconds when Facebook is connected. Uses the Page token from Facebook Connect.",
    oneReply: "Draft one reply through the AI child",
    syncComments: "Sync comments",
    refreshFeed: "Refresh posts & comments",
    allMessages: "All messages",
    enableInstagramFromFacebook: "Enable Instagram from Facebook Page",
    enableInstagramFromFacebookHint: "Uses the Instagram account already linked to your connected Facebook Page — no Instagram login or 2FA.",
    instagramEnabledFromFacebook: "Instagram enabled from Facebook Page",
    instagramSyncStarted: "Instagram posts, comments and DMs are syncing.",
    facebookComments: "Facebook comments",
    instagramComments: "Instagram comments",
    connectInstagramPrompt: "Instagram is not connected. Connect Instagram as the Page admin (Darryl for Nuvo Clinic) from Dashboard / Funnel Builder — DMs and comments auto-sync on connect, then reply here.",
    replyInSocial: "Reply in Social Publisher → Page comments.",
    pendingReply: "Pending reply",
    facebookUser: "Facebook user",
    instagramUser: "Instagram user",
    attachmentOnlyComment: "[Attachment]",
    repliedSkipped: "Replied / skipped",
    commentReplyPlaceholder: "Write a reply…",
    sendReply: "Send reply",
    realFeedNote: "Real Facebook Page posts + Instagram media (when connected). Pending comments first, like Business Suite.",
    igConnectForComments: "Instagram not connected — Connect Instagram as the Page admin (Darryl for Nuvo Clinic); posts, comments and DMs auto-sync on connect.",
    syncFacebookLeads: "Sync Facebook leads",
    facebookLeads: "Facebook leads",
    facebookLeadsSynced: "Facebook leads synced",
    facebookLeadsSyncBackground: "Sync continues in the background — refresh in a minute.",
    facebookLeadsSyncStopWaiting: "Stop waiting",
    facebookLeadAdsGated: "Lead ads are not fully connected yet. Reconnect Facebook and allow everything Meta asks, then sync again.",
    leadSourceAll: "All",
    leadSourceFacebook: "Facebook",
    leadSourceWhatsapp: "WhatsApp",
    leadSourceInstagram: "Instagram",
    syncInstagramLeads: "Sync Instagram leads",
    instagramLeads: "Instagram leads",
    instagramLeadsSynced: "Instagram leads synced",
    instagramDmNotSharedYet: "Instagram connected, but Meta is not sharing customer DM content yet. This usually needs Meta App Review approval. Posts/comments can still sync.",
    instagramDmPartiallyShared: "Instagram connected, but Meta may not be sharing all customer DM content yet. This usually needs Meta App Review approval. Posts/comments can still sync.",
    instagramDmPermissionMissingPlain: "Instagram connected, but message access was not granted during reconnect. Reconnect Facebook on Dashboard and allow Instagram message access. Posts/comments can still sync.",
    instagramSyncRunningPlain: "Instagram connected. DM sync is running now.",
    instagramLastSyncPlain: "Last sync: {time}",
    lastSyncedAtPlain: "Last synced {time}",
    lastMessageAtPlain: "Last message {time}",
    lastSyncUnknown: "Last sync not recorded yet",
    syncingPlain: "Syncing…",
    syncFailedPlain: "Last sync failed — try Sync again.",
    syncPartialPlain: "Last sync only partly finished — try Sync again.",
    syncFailedReconnectPlain: "Last sync failed — reconnect this account, then check again.",
    retrySync: "Retry sync",
    syncNow: "Sync now",
    syncRetryDonePlain: "Sync finished — status updated above.",
    syncRetryFailedPlain: "Sync failed again — reconnect this account, then retry.",
    instagramSyncStorageFailedPlain: "Instagram sync hit a storage error on our side, so some messages may not have imported. Please sync again; if it repeats, contact support.",
    instagramMetaSharedCounts: "Meta shared {fetched} conversation(s); imported {imported} conversation(s) / {messages} message(s).",
    technicalDetails: "Technical details",
    instagramMessageAccess: "Message access",
    instagramAccessGranted: "Granted",
    instagramAccessNotGranted: "Not granted",
    instagramAccessUnknown: "Unknown",
    noChannelSessions: "No {channel} conversations yet.",
    noFacebookLeads: "No Facebook leads yet. Use Sync Facebook leads on Dashboard.",
    turnOnAutoReply: "Turn on auto-reply",
    turnOffAutoReply: "Turn off auto-reply",
    pageComments: "Page comments",
    commentsEmpty: "No comments synced yet.",
    commentsSynced: "Comments synced.",
    aiReply: "AI reply",
    latestActions: "Latest 10",
    latestEmpty: "No posts or AI replies yet.",
    openReply: "Reply",
    postAction: "Post",
    replyLabel: "Reply",
    draftComment: "Draft a reply",
    live: "Live",
    off: "Off",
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
    generateAi: "Generate with AI",
    strategyBasedOn: "Based on your real data:",
    strategySource_seo: "SEO",
    strategySource_geo: "GEO",
    strategySource_gbp: "GBP",
    strategySource_funnel: "Funnel",
    strategySource_chat: "Chat insights",
    strategySource_social: "Social",
    strategyHint_seo_not_connected: "Connect Google Search Console on Dashboard → Google to include search data.",
    strategyHint_seo_no_data: "Search Console connected — click Refresh in Analytics → SEO to sync.",
    strategyHint_geo_no_data: "Run GEO checks in Analytics → GEO to include AI visibility.",
    strategyHint_gbp_approval_pending: "Google Business Profile approval pending — data joins automatically after approval + Refresh.",
    strategyHint_gbp_not_connected: "Connect Google Business Profile on Dashboard → Google.",
    strategyHint_gbp_no_data: "Business Profile connected — click Refresh in Analytics → GBP.",
    strategyHint_funnel_no_data: "No leads/bookings recorded yet.",
    strategyHint_chat_no_data: "No unanswered-question data yet.",
    strategyHint_error: "This data could not be read right now.",
    saveStaffNote: "Save staff note",
    promptOptional: "Optional direction for AI (e.g. focus on reels for nearby customers)",
    aiGenerated: "AI generated",
    generatedOn: "Generated",
    dateBackfilled: "date backfilled",
    staffNote: "Staff note",
    edit: "Edit",
    delete: "Delete",
    deleteStrategyAsk: "Delete this strategy?",
    noStageDataYet: "No data recorded for this stage yet.",
    insightsOk: "Insights",
    refreshInsights: "Refresh insights",
    scopeGranted: "granted",
    scopeNotGranted: "not granted",
    scopeUnknown: "not checked yet — Refresh insights",
    insightsUnavailable: "Insights unavailable",
    last28Days: "last 28 days",
    last30Days: "last 30 days",
    funnelEvent_AWARE: "Saw our offer",
    funnelEvent_ENGAGE: "Started a chat",
    funnelEvent_INTEREST: "Asked about a treatment",
    funnelEvent_BOOKING: "Requested a booking",
    funnelEvent_CONVERTED: "Became a customer",
    funnelEvent_CONVERTED_CUSTOMERS: "Converted customers",
    funnelEvent_STAMP_HOLDERS: "Stamp card holders",
    funnelEvent_REFERRAL_LEADS: "Referral-source leads",
    funnelPopHint: "View people",
    funnelPopSearch: "Search name, channel or topic",
    funnelPopEmpty: "No people recorded for this yet.",
    funnelPopTotal: "people/events",
    funnelPopPrev: "Previous",
    funnelPopNext: "Next",
    funnelAnonymous: "Anonymous visitor",
    funnelOpenChat: "Open chat",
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
    groupMarketing: "Marketing",
    connect: "Connect",
    connected: "Connected",
    disconnect: "Disconnect",
    disconnectAsk: "Disconnect this account?",
    metaGuideTitle: "Connect",
    metaGuideProfile: "Meta connects through the personal Facebook profile that admins your Page and business portfolio — not the Page profile itself.",
    metaGuideSwitch: "If Facebook asks you to switch accounts, switch to that personal admin profile, then choose your business portfolio and Page in the next Meta screens. That is the correct route; your Page is selected after the switch.",
    metaGuidePick: "If you manage several Pages, Antcore will ask you to pick which Page to connect here.",
    metaGuideFeatureUnavailable: "If Meta shows Feature unavailable, please contact Antcore support, then connect again.",
    metaGuideGrant: "Allow everything Meta asks during connection, so messages and comments can sync.",
    metaGuideVerify: "After connecting, check the channel shows Connected with your Page/account name. A login without a selected Page is not connected yet.",
    metaGuideOpenSettings: "Open Meta Business Settings",
    metaGuideOpenApps: "Open Meta for Developers",
    metaGuideContinue: "Continue to Meta",
    metaConnecting: "Connecting to Meta",
    metaConnectingHint: "Opening Meta login — please wait and do not close this window.",
    connectingGoogle: "Connecting to Google",
    googleCalendarExpired: "Google Calendar connection expired — reconnect Google Calendar to resume sync.",
    googleCalendarLastSync: "Last synced",
    googleCalendarTestingNote: "While Google verification is pending (Testing mode), Google expires connections after about 7 days. Reconnecting restores sync; bookings in AntcoreAI are not affected.",
    googleCalendarSyncFailed: "Google Calendar sync failed — try Sync now, or reconnect Google Calendar if it keeps failing.",
    reconnectGoogleCalendar: "Reconnect Google Calendar",
    googleConnectingHint: "Finish sign-in in the Google popup — this updates automatically when it closes.",
    connectPopupBlocked: "Popup blocked — allow popups for antcore.ai, then try again.",
    metaConnectFailed: "Cannot open the Meta login.",
    metaPickTitle: "Choose a Page",
    metaPickBody: "Meta returned several Pages for this login. Pick the Page to connect to this company.",
    metaPickEmpty: "No Page was returned. Click Connect again and select your business and Page in Meta.",
    metaPickFailed: "Page selection expired. Click Connect again.",
    metaPickTimeout: "This is taking longer than usual. Your Page may already be connected — close this, refresh Dashboard to check, or click Connect again.",
    metaSaving: "Saving connection — sync continues in the background",
    telegramToken: "Bot token",
    telegramWhy: "Each company uses its own Telegram bot. This token tells Antcore which bot to answer.",
    telegramHow: "In Telegram, open @BotFather, send /newbot, name the bot, then copy the token it gives you.",
    telegramAfter: "Paste it here and save. Messages a customer sends to that bot are answered by this company's chatbot.",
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
    marketIntro: "Real, admin-approved experts only. Experts sign up at /expert and are listed after approval.",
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
    createVideo: "Create Video Job",
    videoJobs: "Video jobs",
    videoNote: "Connect the platform video key, assign Video generation to an engine, then create a job.",
    socialTabPosts: "Posts",
    socialTabComments: "Comments",
    socialTabAutomation: "Automation",
    engineJobsMoved: "Video jobs and voice jobs are the tabs in Social Publisher.",
    refreshJob: "Refresh",
    jobPosted: "posted",
    jobPending: "pending",
    jobFailed: "failed",
    jobColTitle: "Title",
    jobColPrompt: "Prompt",
    jobColStatus: "Status",
    jobColDetails: "Details",
    openVideo: "Open video",
    openAudio: "Open audio",
    oneCommand: "One command",
    oneCommandHint: "15s video and post Monday to Wednesday",
    oneCommandRun: "Run",
    crmInbox: "WhatsApp inbox",
    crmInboxIntro: "Customers message the clinic number. Staff reply here through the same Meta number. The bot pauses on handover.",
    crmIntegration: "CRM Integration",
    selectLead: "Select a lead",
    replyPlaceholder: "Reply as clinic (same WhatsApp number)",
    resumeBot: "Resume bot",
    handoverBadge: "Handover",
    pendingBookingsBadge: "Waiting bookings",
    handoverStays: "This chat stays with staff until Resume bot.",
    bookedChip: "Booked",
    stampCard: "Stamp card",
    stampEvent: "Event",
    stampGoal: "Stamps",
    stampMonth: "Month",
    stampAdd: "Add",
    stampAddCard: "Add stamp card",
    stampCardAdded: "Stamp card added",
    stampStampAdded: "Stamp added",
    applyStamp: "Apply stamp card",
    viewStamp: "View stamp card",
    stampActive: "Active stamp card",
    stampCardHistory: "Stamp card history",
    stampNoActive: "No active stamp card.",
    stampNoHistory: "No stamp card history yet.",
    stampRedeemedOn: "Redeemed",
    stampSwipe: "Scroll or swipe sideways for more cards",
    stampMoreCards: "More cards",
    stampReward: "Reward",
    stampStatus: "Status",
    stampReadyToRedeem: "Ready to redeem",
    stampToGo: "{n} stamps to go",
    stampPrevCard: "Previous stamp card",
    stampNextCard: "Next stamp card",
    stampAlreadyActive: "Already active",
    stampRemove: "Remove",
    stampRemoveCard: "Remove card",
    stampRemoveConfirm: "Remove the {name} stamp card for this customer? It will disappear from active cards. Stamp card history cannot be deleted.",
    stampCardRemoved: "Stamp card removed",
    stampNoActiveHint: "Tap + Add stamp card above and it will appear here.",
    stampNoEvent: "No stamp event yet.",
    stampCustomerEmpty: "This customer has no stamp event.",
    promoExpired: "Expired",
    promoCategory: "Category",
    promoBirthday: "Birthday promo",
    promoGeneral: "General promo",
    promoStamp: "Stamp card promo",
    promoOther: "Other",
    addStamp: "Add stamp",
    redeemStamp: "Redeem",
    stampClaimed: "Claimed",
    stampHistory: "Stamp history",
    stampClaimHistory: "Claim history",
    stampRedeemed: "Redeemed",
    stampChop: "Stamp",
    phoneBook: "Book from a call",
    phoneCaller: "Caller number",
    phoneTranscript: "What they said",
    promotions: "Promo events",
    promoTitle: "Title",
    promoDetails: "Details",
    promoDescription: "Description",
    promoRemarks: "Remarks",
    promoRemarksHint: "Kept on the promo. Not sent to the customer.",
    promoScheduleBox: "Schedule?",
    promoDateRequired: "Choose a start date and an end date.",
    promoStartRequired: "Choose a start date.",
    promoStartFuture: "Start date must be a future date.",
    promoEndFuture: "End date must be a future date.",
    promoDateFuture: "Start and end must be future dates.",
    promoDateOrder: "End date must be after the start date.",
    promoEdit: "Edit",
    promoEditTitle: "Edit promo event",
    promoAddSchedule: "Add promo event and schedule",
    promoStarts: "Starts",
    promoEnds: "Ends",
    addPromo: "Add promo event",
    deactivate: "Deactivate",
    noLeads: "No leads yet.",
    leadType: "Type",
    tags: "Tags",
    intakeIntro: "When a customer shows interest or wants to book, the bot asks these questions on WhatsApp, in this order. Each reply is stored on that customer's record.",
    questionsTitle: "Questions",
    handoverTitle: "Handover to human rules",
    questionLabel: "Question asked on WhatsApp",
    required: "Mandatory",
    phrases: "Phrases, separated by commas",
    medical: "Medical",
    addRow: "Add",
    deleteSelected: "Delete selected",
    selectRecordToDelete: "Please select a record to delete",
    selectRecordToDeactivate: "Please select a record to deactivate",
    moveUp: "Up",
    moveDown: "Down",
    saved: "Saved",
    answers: "Answers stored",
    knowledgeIntro: "Add the latest facts for this company. Typed notes and the text inside a PDF, Word file, or photo are stored in the knowledge base. The original file is kept so you can download it later.",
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
    knowledgeDelete: "Delete",
    knowledgeDownload: "Download",
    knowledgeBadgeText: "TEXT",
    knowledgeBadgeFile: "FILE",
    knowledgeExtracting: "EXTRACTING",
    knowledgeFailed: "FAILED",
    knowledgeChunk: "{n} chunk",
    knowledgeChunks: "{n} chunks",
    knowledgeAdded: "added {date}",
    knowledgeColType: "Type",
    knowledgeColStatus: "Status",
    knowledgeColDetails: "Details",
    knowledgeColChunks: "Chunks",
    knowledgeColDate: "Date added",
    knowledgeNewest: "Newest first",
    knowledgeOldest: "Oldest first",
    knowledgeParts: "{n} parts",
    knowledgeShow: "Show all",
    knowledgeHide: "Show less",
    knowledgeSelectAll: "Select all",
    knowledgeCount: "{n} of {max} included",
    knowledgeCountPaid: "{n} stored · VIP",
    knowledgeSubscribe: "Upgrade plan",
    knowledgeLimit: "Subscribe more. This knowledge base is full.",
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
    crmTagsDragHint: "Drag the handle to change tag order.",
    promoSchedule: "Promo event",
    campaigns: "WhatsApp Campaigns",
    ads: "Manage ads",
    adsPageTitle: "Manage ads",
    adsPageIntro: "Create, edit, pause and resume your Facebook and Instagram ads. New ads start paused — nothing spends until you confirm.", adsCreateButton: "Create ads", adsAccountLabel: "Ad account",adsDetailOverview:"Performance overview",adsDetailRange:"Date range",adsDetailLoading:"Loading…",adsDetailVideoPlays:"Video plays",adsDetailAvgPlay:"Avg play time",adsDetailHook:"Hook rate",adsDetailHold:"Hold rate",adsDetailWatch:"Time watched",adsDetailDailySpend:"Amount spent by day",adsDetailNoDaily:"No daily data for this date range.",adsDetailActivity:"Activity history",adsDetailNoActivity:"No activity history available from Meta for this item.", adsConnectNote: "Connect Facebook to manage ads here.", adsConnectButton: "Connect Facebook", adsCreateNote: "Your new campaign starts paused. Nothing spends until you confirm.", adsResultsNote: "Results: last 30 days", adsColName: "Name", adsColStatus: "Status", adsColBudget: "Budget", adsColSchedule: "Schedule", adsColResults: "Results", adsColSpend: "Spend", adsColImpressions: "Impressions", adsColClicks: "Clicks", adsColActions: "Actions", adsDuplicate: "Duplicate", adsEmpty: "Nothing here yet.", adsPerDay: "/day", adsSearch: "Search by name", adsColumns: "Columns", adsColOnOff: "On / Off", adsColDelivery: "Delivery", adsColReach: "Reach", adsColFrequency: "Frequency", adsColCostPerResult: "Cost per result", adsColAmountSpent: "Amount spent", adsColEnds: "Ends", adsColCpm: "CPM", adsColLinkClicks: "Link clicks", adsColShopClicks: "Shop clicks", adsColCpcLink: "CPC (cost per link click)", adsColCtrLink: "CTR (link click-through rate)", adsColClicksAll: "Clicks (all)", adsColCostPerClick: "Cost per click", adsColLandingPageViews: "Landing page views", adsWizTabNew: "Create new campaign", adsWizTabExisting: "New ad set or ad", adsWizBuyingType: "Buying type", adsWizAuction: "Auction", adsWizAuctionDesc: "The usual way to buy ads. You set a budget and Meta finds the best audience.", adsWizObjective: "Objective", adsWizObjAwareness: "Awareness", adsWizObjAwarenessDesc: "Show your ad to as many people as possible.", adsWizObjTraffic: "Traffic", adsWizObjTrafficDesc: "Send people to your website or WhatsApp.", adsWizObjEngagement: "Engagement", adsWizObjEngagementDesc: "Get more likes, comments, shares and messages.", adsWizObjLeads: "Leads", adsWizObjLeadsDesc: "Collect enquiries from people interested in your offer.", adsWizObjApp: "App promotion", adsWizObjAppDesc: "Get more people to install or use your app.", adsWizObjSales: "Sales", adsWizObjSalesDesc: "Find people likely to buy from you.", adsWizStepCampaign: "Campaign", adsWizStepAdset: "Ad set", adsWizStepAd: "Ad", adsWizStepReview: "Review", adsWizChooseCampaign: "Choose campaign", adsWizChooseAdset: "Choose ad set (optional)", adsWizNewAdset: "Create a new ad set", adsWizAdsetName: "Ad set name", adsWizLocation: "Location", adsWizAgeFrom: "Age from", adsWizAgeTo: "Age to", adsWizGender: "Gender", adsWizGenderAll: "All", adsWizGenderFemale: "Women", adsWizGenderMale: "Men", adsWizPlacements: "Placements", adsWizUsingAdset: "Using the ad set you chose. Audience and schedule stay as they are.", adsWizAdName: "Ad name", adsWizAdText: "Ad text", adsWizHeadline: "Headline", adsWizCta: "Button", adsWizCtaLearnMore: "Learn more", adsWizCtaShopNow: "Shop now", adsWizCtaSignUp: "Sign up", adsWizCtaSendMessage: "Send message", adsWizWhatsapp: "WhatsApp number", adsWizLink: "Website link", adsWizReviewNote: "Everything is created paused. Nothing spends until you turn it on and confirm.", adsWizBack: "Back", adsWizContinue: "Continue", adsWizCreatePaused: "Create (paused)", adsWizBudgetType: "Budget type", adsWizDailyBudget: "Daily budget", adsWizLifetimeBudget: "Lifetime budget (needs end date)", adsWizInterests: "Interests (optional)", adsWizInterestsHint: "Search interests, e.g. skincare, fitness", adsWizDestination: "Where should people go?", adsWizDestWebsite: "Website", adsWizDestPage: "Facebook Page", adsWizDestLeadForm: "Lead form", adsWizSalesNote: "Sales ads need a website or WhatsApp destination so people can buy or enquire.", adsWizAppNote: "App promotion needs your app store link as a website destination until your app is connected in Meta.", adsWizExistingPost: "Use an existing post (optional)", adsWizNewCreative: "Write a new ad", adsWizImage: "Ad image (optional)", adsWizUploading: "Uploading image…", adsWizNoLeadForm: "No lead form found. Create one in Meta first, then come back.", adsWizPreview: "Preview", adsWizSponsored: "Sponsored", adsWizUpdateAudience: "Update audience (location, age, gender, placements)", adsOngoing: "Ongoing", adsUsingAdsetBudget: "Using ad set budget", adsSelected: "selected", adsSelectAll: "Select all", adsNoMatch: "No ads match your search.", adsBulkEditNote: "Set the same daily budget for all selected.", adsBulkFailed: "could not be updated. Please try again.", adsRangeToday: "Today", adsRangeYesterday: "Yesterday", adsRange7: "Last 7 days", adsRange30: "Last 30 days", adsRange90: "Last 90 days", adsRangeThisMonth: "This month", adsRangeLastMonth: "Last month", adsDeliveryActive: "Active", adsDeliveryOff: "Off", adsDeliveryReview: "In review", adsDeliveryIssue: "Has issues", adsDeliveryDisapproved: "Not approved", adsResultLeads: "Leads", adsResultMessaging: "Messaging conversations", adsResultLinkClicks: "Link clicks", adsResultPurchases: "Purchases", adsResultRegistrations: "Registrations", adsResultViews: "Video views", adsResultEngagement: "Engagement",
    analyticsAdsManageInMarketing: "Manage ads in Marketing",
    campaignsShort: "Campaigns",
    createCampaign: "Create campaign",
    calendar: "Booking calendar",
    catalog: "Catalog",
    catalogHint: "Business type (Service / Retail / Hybrid), service menu, products and orders — one home in Catalog.",
    branches: "Branches",
    promoScheduleIntro: "Send a verified promotion on the clinic WhatsApp number. Choose a monthly day, a custom period, one date, or an interest match.",
    promoSchedulePick: "Promo event",
    promoScheduleMode: "When to send",
    promoScheduleMonthly: "Every month",
    promoScheduleEvery: "Every N days",
    promoScheduleOnce: "Specific date",
    promoScheduleInterest: "Interest match",
    promoScheduleBirthday: "Birthday month",
    promoScheduleBirthdayHint: "Sends once this month to customers whose birthday is in this month. A Malaysian IC fills the month from its first six digits.",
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
    promoScheduleNone: "No promo events yet.",
    promoScheduleLast: "Last run",
    promoSent: "Promotion",
    reminderSent: "Reminder",
    bookings: "Booking",
    bookingEmpty: "No bookings yet.",
    bookingConfirm: "Confirm",
    bookingReject: "Reject",
    bookingConfirmed: "Confirmed",
    bookingRejected: "Rejected",
    bookingWaiting: "Waiting for the team",
    bookingExpired: "Expired",
    bookingConfirmedNote: "Confirmed. The customer was told in the same chat.",
    bookingRejectedNote: "Rejected. The customer was told in the same chat.",
    bookingName: "Name",
    bookingContact: "Contact",
    bookingIc: "IC",
    icShow: "Show",
    icHide: "Hide",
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
    searchUsername: "Search username or contact",
    filterAll: "All",
    clearFilter: "Clear",
    noSessionsMatch: "No sessions match this filter.",
    capturedData: "Captured data",
    cacheHit: "Cache hit",
    deliveryFailed: "Not delivered",
    deliveryMock: "Not delivered — mock Meta is on",
    deliveryRetry: "Retry send",
    deliveryDelivered: "Delivered ✓",
    deliveryRead: "Read ✓✓",
    rateGood: "Good reply",
    rateBad: "Bad reply",
    rateReasonModel: "Model issue",
    rateReasonKnowledge: "Knowledge / RAG",
    rateKnowledgeOnly: "Saved as knowledge issue — model route not changed. Update the knowledge base / RAG docs.",
    rateModelScored: "Counts toward model route",
    noConversations: "No conversations yet.",
    handedToHuman: "handed to human",
    conversationReply: "Reply to the customer",
    conversationSend: "Send",
    conversationHandOver: "Hand to a person",
    conversationHandBack: "Hand back to the bot",
    conversationReplying: "Sending",
    conversationAgent: "Agent",
    conversationNoAgent: "No agent",
    conversationChooseAgent: "Choose an agent",
    conversationGenerate: "Generate reply",
    conversationGenerating: "Generating",
    conversationInterest: "Treatment interest",
    conversationTime: "Preferred time",
    totalLeads: "Total leads",
    dashView: "View",
    dashDetailEmpty: "Nothing here yet.",
    dashOpenCrm: "Open CRM",
    dashOpenChat: "Open chat",
    dashOpenSocial: "Open Social Publisher",
    dashOpenPromo: "Open Promo event",
    dashOpenBilling: "Open Settings & Billing",
    dashOpenBookings: "Open Booking requests",
    dashLoading: "Loading…",
    conversion: "Conversion",
    conversionBasis: "Converted / leads",
    aiToday: "AI actions today",
    todayOps: "Today",
    todayZone: "Asia/Kuala Lumpur",
    todayBookings: "Bookings today",
    todayHandovers: "Open handovers",
    todayHandoverHint: "Open now",
    todayPosts: "Posts scheduled today",
    todayVideos: "Video jobs today",
    todayStamps: "Stamps today",
    todayAi: "AI replies today",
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
    tokenUsageTitle: "Token usage",
    tokenUsageSubtitle: "Bot replies, cache and estimated cost (Asia/Kuala_Lumpur)",
    tokenUsagePerReply: "Tokens / reply",
    tokenUsageToday: "Today",
    tokenUsageTotal: "Total tokens",
    tokenUsageReplies: "replies",
    tokenUsageCache: "Cache hit",
    tokenUsageDeterministic: "no-LLM",
    tokenUsageCost: "Est. cost",
    tokenUsageClarifyHandover: "Clarify / handover",
    tokenUsageByIntent: "By intent",
    tokenUsageByModel: "By model",
    tokenUsageAlert: "Token use today is over 30% above the 7-day average — check for a spike.",
    tokenUsageEstimateNote: "Cost is an estimate from configurable per-provider prices, not billing.",
    tokenUsageRerankTitle: "Rerank (complex questions only)",
    tokenUsageRerankAuxiliary: "Auxiliary · estimated · not in LLM tokens/cost",
    tokenUsageRerankEnabled: "Rerank enabled",
    tokenUsageRerankDisabled: "Rerank not configured",
    tokenUsageRerankZeroNote: "0 calls means no complex or low-confidence reply triggered rerank in this window — simple replies skip it. Metering started 27 Dec 2026; older replies show 0.",
    analyticsAdNote: "Impressions and clicks stay 0 until an ad account is connected.",
    analyticsTrend: "Monthly revenue trend",
    analyticsWeekly: "Weekly",
    analyticsMonthly: "Monthly",
    analyticsQuarterly: "Quarterly",
    analyticsNoRevenue: "No revenue is stored for this period.",
    analyticsReports: "AI-Generated Reports",
    analyticsNoReports: "No reports are stored yet.",
    analyticsReportsExplain: "Owner report from your real SEO, GEO, Business Profile, social, ads, funnel and chat data. Auto-generated every Monday 8am.",
    analyticsReportGenerate: "Generate report",
    analyticsReportGenerating: "Generating report…",
    analyticsReportOpen: "Open",
    analyticsReportDelete: "Delete",
    analyticsReportDeleteAsk: "Delete this report?",
    analyticsReportWeekly: "Weekly auto",
    analyticsReport: "Report",
    analyticsDownload: "Download",
    analyticsSeo: "Google SEO Performance",
    analyticsGeo: "GEO — AI Visibility",
    analyticsGeoScore: "AI visibility score",
    analyticsGeoNoData: "No GEO checks recorded yet — score appears after your team records real ChatGPT / Gemini / Perplexity checks. Nothing is invented.",
    analyticsGeoMention: "Mention rate",
    analyticsGeoCitation: "Citation rate",
    analyticsGeoQueries: "Tracked queries",
    analyticsGeoReadiness: "Entity / FAQ / schema readiness",
    analyticsGeoRecommendations: "Recommendations",
    analyticsGeoAddCheck: "Record a check",
    analyticsGeoImport: "Import CSV",
    analyticsGeoQueryPlaceholder: "Query asked, e.g. best clinic in KL",
    analyticsGeoMentioned: "Mentioned",
    analyticsGeoCited: "Cited (source link)",
    analyticsGeoSave: "Save check",
    analyticsGeoCsvHint: "CSV lines: engine,query,mentioned,cited,position,sourceUrl",
    analyticsGeoAuto: "Automatic checks (API)",
    analyticsGeoAutoNote: "Antcore asks ChatGPT / Gemini / Perplexity APIs and You.com Malaysia search your tracked queries and records mentioned/cited/rank from the real results (model + date shown). API answers can differ from the consumer apps — manual checks stay the ground truth. You.com results are cached weekly per query; free credits expire 60–90 days after signup, so claim them only when ready to use them.",
    analyticsGeoYouCom: "You.com Malaysia search",
    analyticsGeoMentionedShort: "mentioned",
    analyticsGeoCitedShort: "cited",
    analyticsGeoBestRank: "best rank",
    analyticsGeoCompetitors: "Competitors ranked",
    analyticsGeoRunNow: "Run checks now",
    analyticsGeoRunning: "Running checks…",
    analyticsGeoRunningHint: "AI calls — may take a minute, please wait",
    analyticsGeoRerunConfirm: "GEO checks already ran today. Run again now?",
    analyticsGeoSavingQueries: "Saving…",
    analyticsGeoLastRun: "Last run",
    analyticsGeoTrackedQueries: "Tracked queries (one per line, max 10)",
    analyticsGeoSaveQueries: "Save queries",
    analyticsGeoWeekly: "Run weekly automatically (Mon 12am)",
    analyticsGeoTrend: "Mention trend (by week)",
    telemetry: "Telemetry log",
    telemetryTitle: "Telemetry log",
    telemetryIntro: "RQI and RPO are our own API. HTTP_REQ and HTTP_RES are a call to an external API. Operation name is the API name.",
    telemetryEmpty: "No telemetry entries yet.",
    telemetryLoadingMore: "Loading more…",
    telemetryFilters: "Filters",
    telemetryCompany: "Company",
    telemetryCompanyPlaceholder: "Filter company (all if empty)",
    telemetryAllCompanies: "All companies",
    telemetryEventType: "Event type",
    telemetryModule: "Module",
    telemetryWhen: "When",
    telemetryAction: "Action",
    telemetryActor: "Actor",
    telemetryResource: "Resource",
    telemetryMethod: "Method",
    telemetryStatus: "Status",
    telemetryDetail: "Detail",
    telemetrySummary: "Summary",
    telemetrySummaryHint: "Summary list — click a row for payload detail.",
    telemetryOpenDetail: "Open detail",
    telemetryDetailTitle: "Telemetry detail",
    telemetryOperation: "Operation",
    telemetryPayload: "Payload",
    telemetryId: "Id",
    telemetryMessageId: "Message id",
    telemetryDeviceIp: "Device IP",
    telemetryErrorCode: "Error code",
    telemetryErrorReason: "Error reason",
    telemetryErrorSource: "Error source",
    telemetryAll: "All",
    telemetryUsername: "Username",
    telemetryUsernamePlaceholder: "Filter username",
    telemetryFrom: "Start",
    telemetryTo: "End",
    analyticsSeoOff: "Google Search Console is not connected.",
    analyticsConnectGoogle: "Connect Google",
    analyticsReconnectGoogle: "Reconnect",
    analyticsDisconnectGoogle: "Disconnect",
    analyticsGoogleConnected: "Google connected",
    analyticsConnectedAs: "Connected as",
    googleIntegrationSubtitle: "Original Google link (Search Console and YouTube read-only). Analytics SEO and Business Profile now have their own connections.",
    googleCalendarTitle: "Google Calendar",
    googleBusinessSeoTitle: "Google Business + SEO",
    googleCalendarSubtitle: "Bookings sync to Google Calendar",
    googleBusinessSeoSubtitle: "Search Console (SEO) · Business Profile",
    googleCalendarPanelSubtitle: "Connect Google Calendar so confirmed bookings appear there and busy times block new bookings. This does not change Google Business + SEO.",
    googleBusinessSeoPanelSubtitle: "Connect Search Console and Business Profile together for SEO and your Maps/Search listing. This does not change Google Calendar.",
    googleConnectCalendar: "Connect Google Calendar",
    googleConnectBusinessSeo: "Connect Google Business + SEO",
    googleReconnectCalendar: "Reconnect Google Calendar",
    googleReconnectBusinessSeo: "Reconnect Google Business + SEO",
    googleCalendarDisconnectConfirm: "Disconnect Google Calendar? Google Business + SEO stays connected.",
    googleBusinessSeoDisconnectConfirm: "Disconnect Google Business + SEO? Google Calendar stays connected.",
    googleGroupTestingNote: "While Google verification is pending (Testing mode), Google expires connections after about 7 days. Reconnecting this card only restores this card; the other Google card is not affected.",
    googleFeatureCalendar: "Booking calendar",
    googleFeatureCalendarDesc: "Push confirmed bookings to Google Calendar and block busy times.",
    googleFeatureSeo: "Search Console (SEO)",
    googleFeatureSeoDesc: "Website performance in Google Search for Analytics SEO.",
    googleFeatureGbp: "Business Profile",
    googleFeatureGbpDesc: "Maps/Search listing rating, reviews, views and calls.",
    googleNeedsReconnect: "Needs reconnect",
    googleLegacySource: "Connected",
    googleManageInDashboard: "Manage in Dashboard",
    reconnect: "Reconnect",
    googleViewStatus: "View status",
    googleNotConfigured: "Google connection is not set up on the server yet.",
    manageConnection: "Manage connection",
    googleConnectFailed: "Google connection could not be updated \u2014 only the company owner/admin can manage it.",
    analyticsAccountUnknown: "Connected",
    analyticsSeoExplain: "SEO = how your website performs in Google Search: clicks, impressions, CTR, average position and top search terms/pages, from Google Search Console, updated daily at 12am.",
    analyticsGbpExplain: "Your Google Maps/Search business listing: rating, reviews, views, calls, direction requests and top search keywords. Updated daily at 12am.",
    analyticsGeoExplain: "GEO = whether AI assistants (ChatGPT, Gemini, Perplexity) mention and cite your business — separate from Google Search SEO.",
    analyticsSocialTitle: "Social Insights — Facebook & Instagram",
    analyticsSocialExplain: "Views, follows, interactions and visits for the last 30 days vs the previous 30 days, from Meta. Updated daily at 12am.",
    analyticsSocialRefresh: "Refresh",
    analyticsSocialConnected: "Connected",
    analyticsSocialNotConnected: "Not connected",
    analyticsSocialHistorical: "Not connected · historical data",
    analyticsSocialSynced: "Synced",
    analyticsSocialFollowers: "Followers",
    analyticsSocialPermissionMissing: "Some numbers are missing — reconnect Facebook and allow everything Meta asks.",
    analyticsSocialNoData: "No insights synced yet — click Refresh.",
    analyticsSocialConnectHint: "Connect Facebook (Instagram connects together) to sync insights.",
    analyticsSocialPrev30: "prev 30d",
    analyticsSocialTrend: "Views trend (30d)",
    analyticsSocialNoTrend: "No daily trend yet — click Refresh.",
    analyticsSocialAudience: "Audience", analyticsSocialGender: "Gender", analyticsSocialAge: "Age",
    analyticsSocialWomen: "Women", analyticsSocialMen: "Men",
    analyticsSocialTopCities: "Top cities", analyticsSocialTopCountries: "Top countries",
    analyticsSocialTopPosts: "Top posts & stories (30d)", analyticsSocialViews: "Views",
    analyticsSocialReach: "Reach", analyticsSocialInteractions: "Interactions",
    analyticsSocialClicks: "Clicks", analyticsSocialSaved: "Saved", analyticsSocialShares: "Shares",
    analyticsSocialReplies: "Replies", analyticsSocialOpenPost: "Open post",
    analyticsSocialStoryExpired: "Story expired · captured insights",
    analyticsSocialStale: "Last synced snapshot", analyticsSocialSyncing: "Syncing…",
    analyticsSocialViewsBreakdown: "Views breakdown", analyticsSocialOrganic: "From organic",
    analyticsSocialAds: "From ads", analyticsSocialViewsBreakdownUnavailable: "Meta did not return the organic vs ads split for this Page yet. Total views above still include both.", analyticsSocialViewsBreakdownTotalNote: "30-day totals from Meta; daily split not returned.", analyticsSocialPartialSync: "Some optional metrics are unavailable from Meta right now; the numbers shown are up to date.", analyticsSocialViewsBreakdownPostsNote: "From posts published in the last 30 days (lifetime views); Meta did not return the Page-level split.", analyticsSocialWatchTime: "Watch time",
    analyticsSocial3sViews: "3-second video views", analyticsSocialFormats: "Top content formats",
    analyticsSocialPublished: "published", analyticsSocialFormatNote: "From posts synced in the last 30 days.",
    analyticsSocialSyncTimeout: "Sync is taking longer than usual — it continues in the background; reopen Analytics shortly.",
    analyticsSocialPostEngagements: "Post engagements", analyticsSocialEngagementsNote: "Incl. clicks & video plays; differs from Suite content interactions",
    analyticsSocialLinkClicks: "Link clicks", analyticsSocialLinkClicksNote: "Posts published last 30d, lifetime",
    analyticsSocialViewers28: "28-day unique viewers", analyticsSocialViewersPeriod: "Unique viewers in period",
    analyticsSocialViewersDailySum: "Daily unique viewers summed — refresh for period-unique",
    analyticsSocialContacts: "Messaging contacts", analyticsSocialNewContacts: "New contacts",
    analyticsSocialNewContactsCard: "New messaging contacts", analyticsSocialMessageOrders: "Orders from messages",
    analyticsSocialContactsWithOrders: "Contacts with orders", analyticsSocialMessagingConnections: "People you can message",
    analyticsSocialContactsNote: "Some contact numbers are only available in Meta Business Suite.",
    analyticsSocialAudienceTrends: "Audience trends", analyticsSocialFollows: "Follows", analyticsSocialUnfollows: "Unfollows",
    analyticsSocialNetFollows: "Net follows", analyticsSocialMessagingContacts: "Messaging contacts (new)",
    analyticsSocialFollowersLifetime: "Followers (lifetime)", analyticsSocialReturningViewers: "Returning viewers",
    analyticsSocialEngagedFollowers: "Engaged followers", analyticsSocialSuiteOnly: "Meta Business Suite only",
    analyticsAdsManageTitle: "Manage ads", analyticsAdsManageNote: "New ads start paused. Nothing spends until you confirm.", analyticsAdsCreate: "Create campaign (paused)", analyticsAdsName: "Campaign name", analyticsAdsDailyBudget: "Daily budget (RM)", analyticsAdsObjective: "Goal", analyticsAdsPause: "Pause", analyticsAdsResume: "Resume", analyticsAdsEdit: "Edit", analyticsAdsSave: "Save", analyticsAdsCancel: "Cancel", analyticsAdsSample: "Sample", analyticsAdsConfirmTitle: "Start spending?", analyticsAdsConfirmBody: "This will activate the ad and Meta may charge your ad account. Continue only if you approve the budget.", analyticsAdsConfirmYes: "Yes, activate", analyticsAdsCampaigns: "Campaigns", analyticsAdsAdsets: "Ad sets", analyticsAdsAds: "Ads", analyticsAdsPaused: "Paused", analyticsAdsActive: "Active", analyticsAdsScheduled: "Scheduled", analyticsAdsRunning: "Running", analyticsAdsEnded: "Ended", analyticsAdsScheduleStart: "Start", analyticsAdsScheduleEnd: "End (auto-pause)", analyticsAdsScheduleNote: "Schedule (Malaysia time). Meta stops delivery automatically at the end time.", analyticsAdsActivateOnSchedule: "Activate on schedule (can spend — confirmation required)", analyticsSocialAdsTitle: "Ads results (last 30 days)", analyticsSocialAdSpend: "Spend", analyticsSocialAdSuggestion: "Suggested next ad", analyticsSocialAdSuggestionBody: "Boost a {format} post ({views} views, your best format) with a {objective} objective.", analyticsSocialAdTopPost: "Top post:", analyticsSocialAdSuggestionNote: "Suggestion only — no ad is created and no money is spent without your approval.", analyticsSocialAudienceTrendsNote: "Some audience numbers are only available in Meta Business Suite. Net follows = follows − unfollows.",
    analyticsGoogleOff: "Google not connected",
    analyticsGoogleWaiting: "Google connected — keyword data will appear shortly",
    analyticsSeoKeywords: "Keywords tracked",
    usersTitle: "User configuration",
    chatTimeout: "Chat timeout (minutes)",
    chatTimeoutHint: "How long customer silence ends a human handover and returns the chat to the bot. The default is 5 minutes.",
    loginKickout: "Login kick-out (minutes)",
    loginKickoutHint: "How long someone can stay idle before they are signed out. The default is 10 minutes. The shortest time is 5 minutes.",
    usersCompany: "Company",
    usersRole: "Role",
    usersPermission: "Permission",
    usersCreate: "Users",
    usersCode: "Code",
    usersName: "Name",
    usersLogin: "Login ID",
    usersEmail: "Email",
    usersPassword: "Password",
    usersSave: "Save",
    usersSaved: "Saved.",
    usersLocked: "Owner and admin keep every page.",
    usersEmpty: "Nothing here yet.",
    signedIn: "Signed in",
    accountTitle: "User details", accountProfile: "Profile", accountContactSection: "Contact", accountBack: "Back",
    accountName: "Name",
    accountEmail: "Email",
    accountUsername: "Username",
    accountCompany: "Company",
    accountRole: "Role",
    accountContact: "Contact phone / WhatsApp",
    accountContactSave: "Save contact",
    accountContactSaved: "Contact saved.",
    accountSecurity: "Security", accountChangePassword: "Change password", accountCurrentPassword: "Current password", accountNewPassword: "New password (at least 8 characters)", accountPasswordChanged: "Password changed.", account2fa: "Two-factor authentication", account2faOff: "Not available yet", accountSessions: "Sessions", accountSessionCurrent: "This device", accountSignOutAll: "Sign out all sessions", accountNotifications: "Notification preferences", accountNotifyEmail: "Email notifications", accountNotifyWhatsapp: "WhatsApp notifications", accountBillingContact: "Billing contact", accountBillingName: "Billing contact name", accountBillingEmail: "Billing contact email", accountBillingPhone: "Billing contact phone", accountPreferences: "Preferences", accountLanguage: "Language", accountTimezone: "Timezone", accountCurrency: "Currency", accountSaveSettings: "Save settings", accountSettingsSaved: "Settings saved.",
    editPhoto: "Edit photo",
    editPhotoHint: "PNG, JPG, WEBP, or GIF. 3MB or smaller.",
    editPhotoCompany: "This is the company photo. Every person in this company sees it.",
    usersColony: "Colony",
    usersIndustry: "Industry",
    usersIndustryChoose: "Choose industry",
    colonySprout: "Sprout",
    colonySproutFor: "For solo founders and single outlets",
    colonySprout1: "1 AI chatbot",
    colonySprout2: "3 connected channels",
    colonySprout3: "Monthly content calendar",
    colonySprout4: "Lead inbox and basic CRM",
    colonyGrove: "Grove",
    colonyGroveFor: "For growing brands with a small team",
    colonyGroveTag: "Most chosen",
    colonyGrove1: "5 AI chatbots with distinct personalities",
    colonyGrove2: "10 connected channels",
    colonyGrove3: "Funnel builder and follow-up automation",
    colonyGrove4: "Weekly performance reports",
    colonyCanopy: "Agency",
    colonyCanopyFor: "For agencies and multi-outlet groups",
    colonyCanopy1: "999 chatbots and 50 channels",
    colonyCanopy2: "Voice bot and human expert marketplace",
    colonyCanopy3: "White-label client reporting",
    colonyCanopy4: "Priority onboarding",
    billingTitle: "Billing",
    billingSubtitle: "Currently {colony} — {status}. {mode} New plans are billed in RM.",
    billingModePlatform: "Mode: platform tokens (we meter and bill).",
    billingModeByok: "Mode: byok tokens (your key).",
    planFree: "Free",
    planFreeFor: "Starter — try the platform",
    planFree1: "1 chatbot",
    planFree2: "20 knowledge items",
    planFree3: "1 channel",
    planFree4: "50,000 tokens / mo",
    planFree5: "Platform tokens only",
    planSprout: "Sprout",
    planSproutFor: "Solo clinic or shop",
    planSprout1: "1 chatbot",
    planSprout2: "200 knowledge items",
    planSprout3: "3 channels",
    planSprout4: "500,000 tokens / mo",
    planSprout5: "BYOK allowed",
    planGrove: "Grove",
    planGroveFor: "Multi-outlet SME",
    planGrove1: "5 chatbots",
    planGrove2: "2,000 knowledge items",
    planGrove3: "10 channels",
    planGrove4: "5,000,000 tokens / mo",
    planGrove5: "BYOK allowed",
    planCanopy: "Agency",
    planCanopyFor: "Agency / enterprise",
    planCanopy1: "999 chatbots",
    planCanopy2: "50,000 knowledge items",
    planCanopy3: "50 channels",
    planCanopy4: "50,000,000 tokens / mo",
    planCanopy5: "BYOK allowed",
    planDefault: "Default",
    planCurrent: "Current",
    planSwitch: "Switch plan",
    billingSwitchTitle: "Switch plan?",
    billingCurrentPlan: "Current plan",
    billingNewPlan: "New plan",
    billingDowngradeNote: "You still have an ongoing {current} subscription until {date}. Do you want to downgrade to {target} from the next cycle? You keep {current} until then.",
    billingUpgradeNote: "Upgrade to {target} at {price} takes effect immediately after checkout.",
    billingConfirmDowngrade: "Downgrade from next cycle",
    billingConfirmUpgrade: "Upgrade now",
    billingCancel: "Cancel",
    billingPendingDowngrade: "Switch to {target} ({interval}) scheduled for {date}. {current} stays active until then. No charge now.",
    billingCancelPending: "Cancel pending downgrade",
    billingStop: "Cancel subscription",
    billingStopTitle: "Cancel subscription?",
    billingStopNote: "You keep access until {date} (end of the current period), then the subscription stops. You can resume anytime before that.",
    billingStopImmediate: "Cancel immediately instead (access stops now)",
    billingStopConfirm: "Cancel at period end",
    billingStopConfirmNow: "Cancel now",
    billingCancellingBanner: "Subscription stops on {date}. You keep access until then.",
    billingResume: "Resume subscription",
    billingHistory: "Subscription history",
    billingHistoryEmpty: "No successful payments yet.",
    billingManage: "Manage subscription",
    billingManageLine: "Update card, download invoices, or cancel.",
    billingPortal: "Open Stripe billing portal",
    billingMonthly: "Monthly",
    billingYearly: "Yearly",
    billingIntervalLabel: "Billing interval",
    billingYearlySave: "Yearly saves {pct}%",
    billingMonthlyNote: "Billed every month in RM.",
    billingYearlyNote: "Per-month price shown; billed once a year in RM.",
    billingPerMonth: "mo",
    billingPerYear: "yr",
    billingBilledMonthly: "Billed monthly",
    billingBilledYearly: "Billed yearly: {total}/yr",
    billingCustom: "Custom",
    billingContactSales: "Contact sales",
    billingAgencyNote: "Custom pricing — talk to us",
    billingMoveToRm: "Move to RM pricing",
    billingSwitchInterval: "Switch interval",
    billingGrandfathered: "You are on a grandfathered USD plan ({price}/mo). That price stays until {date} — we will not charge you the new RM price by surprise. Switching to RM is scheduled for cycle end, and you complete checkout then.",
    billingGrandfatheredShort: "Your current price: {price}/mo (grandfathered)",
    billingMyrNotConfigured: "Stripe MYR prices are not set up yet. Sync Stripe prices to create Sprout/Grove RM prices in Stripe automatically — checkout then charges in RM for real.",
    billingStripeSecretMissing: "Stripe is not set up: the server is missing STRIPE_SECRET_KEY. Set it in the server .env and restart, then Sync Stripe prices. No card can be charged until then.",
    billingStripeMock: "Mock payment mode is on (APP_MOCK_PAYMENT). Plan switches activate with no card charged.",
    billingStripeSync: "Sync Stripe prices",
    billingStripeSynced: "Stripe MYR prices are ready. Checkout is live in RM.",
    billingStripeSyncFailed: "Stripe price sync failed. Check the server Stripe key, then try again.",
    billingPendingCheckoutDue: "Your switch to {target} ({interval}) is due. Complete the RM checkout to continue on {target}; {current} stays until you do.",
    billingCompleteCheckout: "Complete RM checkout",
    billingCompleteCheckoutNote: "Complete checkout now to start {target} at {price}. This is the first RM charge — nothing was charged before this.",
    billingPendingSwitchNote: "No charge now. You keep {current} until {date}. {target} at {price} starts from the next cycle; if a checkout is needed, you complete it then. You can cancel this pending switch anytime before that.",
    billingConfirmPendingSwitch: "Schedule switch",
    chatHi: "Hi, {name}.",
    chatHiPlain: "Hi.",
    chatIsolated: "Each chatbot is fully isolated — knowledge, chat history, and cache belong to that clinic only. The more you curate, the smarter each one becomes.",
    chatThisMonth: "This month",
    chatTokensUsed: "tokens used",
    chatQuotaLine: "{pct}% of {colony} plan quota",
    chatCacheRate: "Cache hit rate",
    chatServed: "{n} answers served without LLM",
    chatbotCount: "Chatbots",
    chatYours: "Your chatbots",
    chatCreate: "+ Create new chatbot",
    chatLive: "LIVE",
    chatDraft: "DRAFT",
    chatChannelCount: "{n} channels",
    chatChannelShared: "Shared company number",
    chatUnanswered: "{n} unanswered",
    chatKnowledge: "knowledge",
    chatCache30: "cache hits 30d",
    chatMessages30: "messages 30d",
    chatBasics: "Basics",
    chatBotName: "Bot name (shown to customers)",
    chatNamePh: "e.g. Luna from Glow Clinic",
    chatIndustry: "Industry",
    chatIndustryPh: "e.g. aesthetic clinic",
    chatLanguage: "Primary language",
    chatProvider: "LLM provider",
    chatGreeting: "Greeting message",
    chatGreetingPh: "Leave blank for default",
    chatPersonality: "Personality",
    chatVibe: "Choose the vibe. Change anytime.",
    chatContext: "Extra business context (optional)",
    chatContextPh: "e.g. We only book appointments Mon–Sat 10am–7pm.",
    chatCreateTitle: "Create a chatbot",
    chatCreateLead: "Give the bot a name and a voice. It keeps its own QA cache, isolated from any other clinic.",
    chatCancel: "Cancel",
    chatCreateBot: "Create chatbot",
    langEnglish: "English",
    langMalay: "Bahasa Malaysia",
    langMandarin: "Mandarin",
    langCantonese: "Cantonese",
    botGentle: "Gentle & Empathetic",
    botGentleDetail: "Warm, patient, soft-spoken. Best for healthcare, wellness, counseling.",
    botProfessional: "Professional & Direct",
    botProfessionalDetail: "Clear, concise, business-like. Best for B2B, legal, finance, consulting.",
    botPlayful: "Playful & Friendly",
    botPlayfulDetail: "Chatty, fun, uses emojis. Best for F&B, lifestyle, fashion, youth brands.",
    botConfident: "Confident & Cocky",
    botConfidentDetail: "Bold, assertive, with swagger. Best for luxury, performance, lifestyle premium brands.",
    botCalm: "Calm & Trustworthy",
    botCalmDetail: "Measured, reassuring, patient. Best for insurance, medical, financial services.",
    botChatty: "Chatty & Warm",
    botChattyDetail: "Hospitality-first, remembers the customer. Best for hotels, restaurants, aesthetics.",
    botExpert: "Expert & Technical",
    botExpertDetail: "Deep product knowledge, precise, no fluff. Best for engineering, automotive, specialty equipment.",
    botBrief: "Short & simple",
    botBriefDetail: "Few words. One clear answer. No extra chat.",
    botPleasing: "Eager to please",
    botPleasingDetail: "Agreeable and warm. Softens a no, and looks for a yes the customer can accept.",
    botSalesfriendly: "Salesperson · Friendly",
    botSalesfriendlyDetail: "Benefit, one qualifying question, honest objection handling, clear booking/deposit next step.",
    botSalesconsultant: "Salesperson · Consultant",
    botSalesconsultantDetail: "Diagnose need and constraints first, compare suitable options, then recommend.",
    botSalescloser: "Salesperson · Closer",
    botSalescloserDetail: "Confident close with a specific booking/deposit choice. No fake urgency or pressure.",
    botFriendly: "Friendly",
    botFriendlyDetail: "Warm and natural, no hard sell, still guides to a useful next step.",
    botMalaysia: "Malaysia style",
    botMalaysiaDetail: "Natural EN/BM/Manglish mix, warm lah/ya sparingly, never caricature.",
    chatTonePreview: "Tone preview / test",
    chatTonePreviewNote: "Sample only — not sent to customers. Uses the modes selected above, even before saving.",
    chatToneSamplePlaceholder: "Type a sample customer message",
    chatTonePreviewButton: "Preview reply",
    chatCharacter: "Character",
    chatCharacterLead: "Pick any combination. Customers hear this voice.",
    chatCharacterSave: "Save character",
    chatCharacterSaved: "Character saved. New replies use it.",
    chatCharacterNone: "Create a chatbot before choosing a character.",
    chatCharacterBot: "Chatbot",
    soon: "Soon",
    digestTitle: "Bot learning digest",
    digestSummary: "{n} waiting for review: {u} unanswered, {c} corrections.",
    digestOldest: "Oldest waiting {d} day(s).",
    digestAllClear: "All clear — no corrections or unanswered questions waiting.",
    digestReview: "Review",
    digestDismiss: "Dismiss for today",
    digestReviewTitle: "Review bot learning",
    digestReviewLead: "Knowledge = documents the bot searches. Memory = confirmed facts the bot trusts first. Approve to knowledge, or approve as memory — nothing is learned until you approve.",
    digestUnanswered: "Unanswered",
    digestCorrection: "Correction",
    digestBotSaid: "Bot said:",
    digestAnswerPlaceholder: "Write the correct answer…",
    digestApprove: "Approve",
    digestReject: "Reject",
    evalTitle: "Bot evaluation",
    evalLead: "Checks retrieval (Recall@k, nDCG) and groundedness (answer numbers vs evidence) against golden cases. Each case drafts one answer, so a run uses model tokens.",
    evalRun: "Run evaluation",
    evalRunning: "Running",
    evalCases: "Cases",
    evalAllCases: "All",
    evalPass: "Pass",
    evalFail: "Fail",
    evalGatePass: "Gate passed",
    evalGateFail: "Gate not passed",
    evalSummary: "{passed}/{total} cases passed · {scored} retrieval-scored",
    evalNotScored: "not scored",
    evalCitation: "Citation precision",
    evalGrounded: "Grounded rate",
    evalAccuracy: "Accuracy",
    evalHandover: "Handover rate",
    evalJudge: "LLM judge",
    evalHistoryNotSaved: "Run finished but history could not be saved.",
    evalAnswer: "Answer",
    evalExpected: "Expected evidence",
    evalRetrieved: "Retrieved (best first)",
    evalNoRetrieved: "Nothing retrieved.",
    evalUnsupported: "Unsupported numbers",
    evalUngrounded: "unsupported number",
    evalHistory: "Past runs",
    evalNoHistory: "No evaluation runs yet.",
    traceWhy: "Why this answer",
    traceTitle: "Why this answer",
    traceStaffOnly: "Staff only — customers never see this.",
    traceNone: "No retrieval trace was recorded for this message.",
    traceModel: "Model / route",
    traceOutcome: "Outcome",
    traceConfidence: "Confidence",
    traceKnowledgeVersion: "Knowledge version",
    traceBudget: "Context budget",
    traceEvidence: "Evidence used ({n})",
    traceCache: "Answered from the FAQ cache — no knowledge retrieval ran for this message.",
    traceGreeting: "Greeting reply — no knowledge retrieval ran for this message.",
    traceNoPassages: "No evidence passages entered the prompt for this reply.",
    traceEffective: "effective",
    traceKeywordHit: "keyword hit",
    traceNeighbor: "neighbour chunk",
    traceScores: "vector {cos} · keyword {kw} · fused {score} · rerank {rerank}",
    traceMemoryUsed: "Curated memory used ({n})",
    traceMemoryBadge: "Curated memory",
    traceMemoryWins: "confirmed fact, trusted first over knowledge documents",
    memoryTab: "Memory",
    memoryTabKnowledge: "Knowledge",
    memoryTitle: "Curated memory",
    memoryExplain: "Memory = confirmed facts the bot trusts first.",
    memoryKnowledgeExplain: "Knowledge = documents the bot searches.",
    memorySeedNote: "Auto-drafted proposals: {n} waiting. Nothing is trusted until you approve it.",
    memoryManualShow: "Add manually (optional)",
    memoryManualHide: "Hide manual add",
    memorySourceSetup: "From business setup",
    memorySourceCustomerChat: "From customer chat",
    memorySourceBooking: "From bookings",
    memorySourceLead: "From customer details",
    custMemoryProposals: "Auto-drafted proposals ({n})",
    custMemoryProposalRejected: "Proposal rejected.",
    memoryLead: "Knowledge = documents the bot searches. Memory = confirmed facts the bot trusts first. Proposals are auto-drafted from your setup, knowledge, corrections and chats — just approve, edit or reject. You do not need to write memory from scratch.",
    memoryShowHistory: "Show superseded / deleted",
    memoryCategory: "Category",
    memoryCatPolicies: "Policies",
    memoryCatPricing: "Pricing notes",
    memoryCatServices: "Services",
    memoryCatTone: "Tone / Preferences",
    memoryCatOperations: "Operations",
    memoryCatGeneral: "General",
    memoryTitlePlaceholder: "Fact title, e.g. Opening hours",
    memoryContentPlaceholder: "The current fact, e.g. Open daily 10am-7pm. Last entry 6:30pm.",
    memoryEffective: "Effective",
    memoryUpdated: "Updated",
    memoryAdd: "Add memory",
    memorySaving: "Saving",
    memorySaved: "Memory saved. New replies use it first.",
    memoryNoSensitive: "Never store IC numbers, card details, passwords or customer medical detail here.",
    memoryEmpty: "No confirmed memory yet. Approve an auto-drafted proposal above and the bot will trust that fact first, ahead of knowledge documents.",
    memorySuperseded: "Superseded — bot uses newer version",
    memoryDeleted: "Deleted",
    memoryRetire: "Retire (supersede)",
    memoryRetired: "Retired. The bot no longer uses this version.",
    memoryDeleteConfirm: "Delete this memory? The bot will stop using it. History is kept for audit.",
    memoryDeletedNote: "Memory deleted.",
    memoryHistory: "Version history",
    memoryEdit: "Edit memory",
    memoryEditLead: "Saving creates a new version and supersedes the old one. The old version stays in history and stops being used.",
    memorySaveNewVersion: "Save as new version",
    memorySourceManual: "Manual",
    memorySourceCorrection: "Staff correction",
    memorySourceKnowledge: "From knowledge document",
    memorySourceUnanswered: "Unanswered question",
    memoryProposals: "Memory proposals",
    memoryProposalsLead: "Auto-drafted from business setup, knowledge documents, staff corrections and unanswered questions. Approve, edit or reject — nothing is trusted until you approve.",
    memoryProposalsEmpty: "No proposals waiting.",
    memoryProposalPlaceholder: "Write the correct fact to remember…",
    memoryApprove: "Approve as memory",
    memorySensitiveWarn: "Contains sensitive detail — remove it before saving.",
    digestMemoryProposals: "{n} memory proposal(s) waiting — approve as curated memory in Review or Train bot > Memory. {m} active memor{ies}.",
    custMemoryTitle: "Customer memory",
    custMemoryLead: "Auto-drafted from this customer's chats, bookings and details — approve, edit or reject. The customer never writes this. Shared across linked channels for this business only; never IC, payment or medical detail.",
    custMemoryEmpty: "Nothing remembered yet. Add a preference below or let the bot learn from chats.",
    custMemoryShared: "Shared across linked channels",
    custMemoryChats: "{n} previous chats",
    custMemoryLastBooking: "Last booking",
    custMemoryFacts: "Preferences (one Key=value per line)",
    custMemoryLanguage: "Preferred language",
    custMemoryStaffNote: "Staff correction note",
    custMemoryStaffNotePlaceholder: "e.g. Prefers Sundays, not Saturdays",
    custMemoryBookingHistory: "Booking history summary",
    custMemorySave: "Save memory",
    custMemorySaved: "Customer memory saved.",
    custMemoryOptOut: "Opt out of memory",
    custMemoryOptOutConfirm: "Turn off memory for this customer? Remembered preferences and booking history will be cleared.",
    custMemoryOptedOut: "Memory is off for this customer. The bot does not remember preferences or booking history.",
    custMemoryOptedOutNote: "Memory turned off and cleared.",
    custMemoryOptIn: "Turn memory back on",
    custMemoryOptedIn: "Memory turned back on.",
    custMemoryDelete: "Delete memory",
    custMemoryDeleteConfirm: "Delete this customer's memory for this business? Conversation and bookings stay.",
    custMemoryDeleted: "Customer memory deleted.",
    usersFilter: "Filter",
    usersEdit: "Edit",
    usersDelete: "Delete",
    usersCancel: "Cancel",
    usersActions: "Actions",
    usersNew: "+ New",
    usersCreateAction: "Create",
    usersDeleteSelected: "Delete selected",
    confirmDeleteTitle: "Delete?",
    confirmDeactivateTitle: "Deactivate?",
    confirmDeleteOne: "This will delete this row.",
    confirmDeleteMany: "This will delete {n} rows.",
    confirmDeletePassword: "Your password",
    confirmDeletePasswordHint: "Type your password to delete",
    confirmDeactivateOne: "This will deactivate this row.",
    confirmDeactivateMany: "This will deactivate {n} rows.",
    confirmDeactivateCompanyOne: "This will deactivate this company and every user in it.",
    confirmDeactivateCompanyMany: "This will deactivate {n} companies and every user in those companies.",
    usersActivate: "Activate",
    usersStatus: "Status",
    roleOwner: "Owner",
    roleStaff: "Staff",
    roleAdmin: "Admin",
    roleSuperuser: "Superuser",
    usersKeepOwner: "A company must keep at least one owner.",
    superuserPermissionKept: "The Antcore superuser permission cannot be deleted.",
    superuserPermissionKeptNote: "The Antcore superuser permission was kept."
  },
  ms: {
    login: "Log masuk",
    email: "Nama pengguna",
    password: "Kata laluan",
    enter: "Log masuk",
    hint: "Guna e-mel dan kata laluan syarikat anda, atau teruskan dengan akaun Google yang menggunakan e-mel itu.",
    idleSignedOut: "Anda telah log keluar kerana tiada aktiviti.",
    sample: "Contoh: billing@demo-clinic.local / demo-clinic",
    dashboard: "Papan pemuka",
    mobile: "Mudah alih",
    onboarding: "Wizard persediaan",
    setupBannerTitle: "Selesaikan persediaan perniagaan anda",
    setupBannerBody: "Senarai semak 15 minit: sambung saluran, import harga, tetapkan waktu tempahan, uji DM, mula beroperasi.",
    setupCompleteTitle: "Persediaan siap — anda sudah beroperasi 🎉",
    setupCompleteBody: "Persediaan anda 100% siap, jadi Wizard persediaan disembunyikan dari bar sisi. Buka semula bila-bila masa dari Tetapan & bil.",
    setupReopen: "Buka semula wizard persediaan",
    setupReopenHint: "Jalankan wizard persediaan 6 langkah semula bila-bila masa — semak saluran, pengetahuan, kalendar dan kesihatan go-live.",
    setupDismiss: "Tutup",
    setupNextStep: "Seterusnya: langkah",
    setupResume: "Sambung persediaan",
    setupScore: "Skor persediaan",
    engine: "Enjin AI",
    funnel: "Pembina corong",
    social: "Penerbit sosial",
    child: "Chatbot",
    crm: "CRM & integrasi",
    intake: "Soalan WhatsApp",
    knowledge: "Pengetahuan",
    market: "Pasaran manusia",
    expertApprovals: "Kelulusan pakar",
    analytics: "Analitik & laporan",
    payments: "Pembayaran",
    wallet: "Wallet",
    waba: "WhatsApp setup",
    widget: "Widget laman web",
    paymentHistory: "Sejarah pembayaran",
    paymentHistoryEmpty: "Belum ada pembayaran untuk pelanggan ini.",
    paymentTotalPaid: "Jumlah dibayar (bersih)",
    support: "Sokongan & SLA",
    integrations: "Integrasi",
    billing: "Tetapan & bil",
    users: "Konfig pengguna",
    routing: "Model Route",
    routingHint: "Buka industri untuk sunting susunan model Foto, Cina, teknikal, dan umum — lalai dan dipelajari.",
    routingSaved: "Susunan disimpan.",
    routingSaveFailed: "Susunan tidak dapat disimpan.",
    models: "Model LLM",
    modelsTitle: "Model LLM",
    modelsHint: "Pilih model sembang untuk setiap LLM platform. Biar lalai env untuk kekalkan tetapan pelayan.",
    modelsProvider: "Pembekal",
    modelsDbModel: "Model pangkalan data",
    modelsPrice: "Harga",
    modelsPerMillion: "/1J",
    modelsPriceUnknown: "lihat pembekal",
    modelsEnvPrice: "env",
    modelsUseEnv: "Lalai env",
    modelsPriceNote: "Harga senarai ialah USD per 1J token (input / output), sehingga",
    modelsSavePriceHint: "Harga sebelum simpan",
    modelsNoChanges: "Tiada perubahan untuk disimpan.",
    modelsEnv: "Lalai env",
    modelsEffective: "Berkuat kuasa",
    modelsSource: "Sumber",
    modelsSourceDb: "pangkalan data",
    modelsSourceEnv: "env",
    modelsBlankEnv: "lalai env",
    modelsSave: "Simpan model",
    modelsSaved: "Id model disimpan.",
    modelsSaveFailed: "Id model tidak dapat disimpan.",
    routingIndustry: "Industri",
    routingPhoto: "Foto",
    routingChinese: "Cina",
    routingTechnical: "Soalan teknikal",
    routingGeneral: "Soalan umum",
    routingStatus: "Status",
    routingLastRearranged: "Terakhir disusun semula",
    routingLearning: "Belajar",
    routingDefault: "Lalai",
    routingBack: "Industri",
    routingDefaultOrder: "Susunan lalai anda",
    routingLearnedOrder: "Susunan yang dipelajari",
    routingBotUsesNow: "Bot guna ini sekarang",
    routingDefaultHint: "Seret model selepas kembang, kemudian Save kad ini.",
    routingUnsaved: "Perubahan belum disimpan — klik Save pada kad ini.",
    routingLearningIdle: "Pembelajaran bermula selepas cukup penilaian bagi setiap model.",
    routingLearningOn: "Pembelajaran aktif — bot guna susunan dipelajari bila model cukup rating.",
    routingLearningOff: "Masih guna susunan lalai. Pembelajaran bermula selepas cukup penilaian staf.",
    routingOpenIndustry: "Buka industri untuk sunting Foto, Cina, dan susunan soalan.",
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
    account: "Akaun",
    close: "Tutup",
    collapse: "Tutup bar sisi",
    expand: "Buka bar sisi",
    when: "Masa jadual",
    media: "URL media",
    igMedia: "Instagram memerlukan URL media.",
    posts: "Siaran",
    postDetail: "Butiran siaran",
    postedAt: "Masa disiar",
    externalPostId: "Id siaran luar",
    whatsappCta: "Pautan WhatsApp",
    createdAt: "Dicipta",
    autoPost: "Auto-siaran",
    autoPostOff: "Auto-siaran belum hidup.",
    autoPostReady: "Bila hidup, antcore jadualkan satu siaran AI Facebook pada hari dipilih (Asia/Kuala_Lumpur). Menggunakan token Page selepas Facebook Connect.",
    turnOnAutoPost: "Hidupkan auto-siaran",
    turnOffAutoPost: "Matikan auto-siaran",
    autoPostHourLabel: "Siar sekitar",
    editAutoPostSettings: "Edit tetapan",
    autoPostContentLabel: "Terangkan kandungan",
    autoPostContentHint: "cth. Promosikan set makan tengah hari dan menu baharu, nada mesra, dalam Bahasa Melayu dan Inggeris. Sebut tempahan WhatsApp.",
    autoPostContentRequired: "Terangkan kandungan dahulu, supaya AI tahu apa yang hendak disiarkan.",
    autoPostTimeLabel: "Masa siaran",
    autoPostTimeRequired: "Tetapkan masa siaran.",
    autoPostDaysLabel: "Hari",
    autoPostDaysRequired: "Pilih sekurang-kurangnya satu hari.",
    autoPostConnectFirst: "Sambungkan Facebook Page anda dahulu, kemudian hidupkan auto-siaran.",
    selected: "Dipilih",
    cancel: "Batal",
    posted: "disiar",
    autoReply: "Balasan auto AI",
    autoReplyOff: "Balasan auto tidak disambung.",
    autoReplyReady: "Tarik komen Page dan balas dengan AI syarikat. Komen disegerakkan setiap 30 saat bila Facebook disambung. Menggunakan token Page selepas Facebook Connect.",
    oneReply: "Draf satu balasan melalui anak AI",
    syncComments: "Segerakkan komen",
    refreshFeed: "Segar semula pos & komen",
    allMessages: "Semua mesej",
    enableInstagramFromFacebook: "Aktifkan Instagram dari Page Facebook",
    enableInstagramFromFacebookHint: "Guna akaun Instagram yang sudah dipautkan pada Page Facebook anda — tiada log masuk Instagram atau 2FA.",
    instagramEnabledFromFacebook: "Instagram diaktifkan dari Page Facebook",
    instagramSyncStarted: "Pos, komen dan DM Instagram sedang disegerakkan.",
    facebookComments: "Komen Facebook",
    instagramComments: "Komen Instagram",
    connectInstagramPrompt: "Instagram belum disambung. Sambungkan Instagram sebagai admin Page (Darryl untuk Nuvo Clinic) dari Dashboard / Funnel Builder — DM dan komen auto-sync bila disambung.",
    replyInSocial: "Balas dalam Social Publisher → Komen Page.",
    pendingReply: "Menunggu balasan",
    facebookUser: "Pengguna Facebook",
    instagramUser: "Pengguna Instagram",
    attachmentOnlyComment: "[Lampiran]",
    repliedSkipped: "Dibalas / dilangkau",
    commentReplyPlaceholder: "Tulis balasan…",
    sendReply: "Hantar balasan",
    realFeedNote: "Pos sebenar Page Facebook + media Instagram (bila disambung). Komen menunggu di atas, seperti Business Suite.",
    igConnectForComments: "Sambungkan Instagram untuk ambil pos dan komennya di sini.",
    syncFacebookLeads: "Segerakkan prospek Facebook",
    facebookLeads: "Prospek Facebook",
    facebookLeadsSynced: "Prospek Facebook disegerakkan",
    facebookLeadsSyncBackground: "Penyegerakan diteruskan di latar belakang — muat semula sebentar lagi.",
    facebookLeadsSyncStopWaiting: "Berhenti menunggu",
    facebookLeadAdsGated: "Iklan lead belum bersambung sepenuhnya. Sambung semula Facebook dan benarkan semua yang Meta minta, kemudian segerak semula.",
    leadSourceAll: "Semua",
    leadSourceFacebook: "Facebook",
    leadSourceWhatsapp: "WhatsApp",
    leadSourceInstagram: "Instagram",
    syncInstagramLeads: "Segerakkan prospek Instagram",
    instagramLeads: "Prospek Instagram",
    instagramLeadsSynced: "Prospek Instagram disegerakkan",
    instagramDmNotSharedYet: "Instagram disambung, tetapi Meta belum berkongsi kandungan DM pelanggan lagi. Biasanya ini memerlukan kelulusan Meta App Review. Pos/komen masih boleh disegerakkan.",
    instagramDmPartiallyShared: "Instagram disambung, tetapi Meta mungkin belum berkongsi semua kandungan DM pelanggan lagi. Biasanya ini memerlukan kelulusan Meta App Review. Pos/komen masih boleh disegerakkan.",
    instagramDmPermissionMissingPlain: "Instagram disambung, tetapi akses mesej tidak diberikan semasa sambung semula. Sambung semula Facebook di Dashboard dan benarkan akses mesej Instagram. Pos/komen masih boleh disegerakkan.",
    instagramSyncRunningPlain: "Instagram disambung. Penyegerakan DM sedang berjalan.",
    instagramLastSyncPlain: "Penyegerakan terakhir: {time}",
    lastSyncedAtPlain: "Terakhir disegerakkan {time}",
    lastMessageAtPlain: "Mesej terakhir {time}",
    lastSyncUnknown: "Penyegerakan terakhir belum direkodkan",
    syncingPlain: "Sedang menyegerak…",
    syncFailedPlain: "Penyegerakan terakhir gagal — cuba segerak semula.",
    syncPartialPlain: "Penyegerakan terakhir hanya sebahagian selesai — cuba segerak semula.",
    syncFailedReconnectPlain: "Penyegerakan terakhir gagal — sambung semula akaun ini, kemudian semak lagi.",
    retrySync: "Cuba segerak semula",
    syncNow: "Segerak sekarang",
    syncRetryDonePlain: "Penyegerakan selesai — status dikemas kini di atas.",
    syncRetryFailedPlain: "Penyegerakan gagal lagi — sambung semula akaun ini, kemudian cuba lagi.",
    instagramSyncStorageFailedPlain: "Penyegerakan Instagram menghadapi ralat storan di pihak kami, jadi sebahagian mesej mungkin tidak diimport. Sila segerak semula; jika berulang, hubungi sokongan.",
    instagramMetaSharedCounts: "Meta berkongsi {fetched} perbualan; diimport {imported} perbualan / {messages} mesej.",
    technicalDetails: "Butiran teknikal",
    instagramMessageAccess: "Akses mesej",
    instagramAccessGranted: "Diberikan",
    instagramAccessNotGranted: "Tidak diberikan",
    instagramAccessUnknown: "Tidak diketahui",
    noChannelSessions: "Belum ada perbualan {channel}.",
    noFacebookLeads: "Belum ada prospek Facebook. Guna Segerakkan prospek Facebook di Dashboard.",
    turnOnAutoReply: "Hidupkan balasan auto",
    turnOffAutoReply: "Matikan balasan auto",
    pageComments: "Komen Page",
    commentsEmpty: "Belum ada komen disegerakkan.",
    commentsSynced: "Komen disegerakkan.",
    aiReply: "Balasan AI",
    latestActions: "10 terkini",
    latestEmpty: "Belum ada siaran atau balasan AI.",
    openReply: "Balasan",
    postAction: "Siaran",
    replyLabel: "Balasan",
    draftComment: "Draf balasan",
    live: "Hidup",
    off: "Mati",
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
    generateAi: "Jana dengan AI",
    strategyBasedOn: "Berdasarkan data sebenar anda:",
    strategySource_seo: "SEO",
    strategySource_geo: "GEO",
    strategySource_gbp: "GBP",
    strategySource_funnel: "Corong",
    strategySource_chat: "Cerapan sembang",
    strategySource_social: "Sosial",
    strategyHint_seo_not_connected: "Sambungkan Google Search Console di Dashboard → Google untuk data carian.",
    strategyHint_seo_no_data: "Search Console disambungkan — klik Refresh di Analitik → SEO untuk segerak.",
    strategyHint_geo_no_data: "Jalankan semakan GEO di Analitik → GEO untuk keterlihatan AI.",
    strategyHint_gbp_approval_pending: "Kelulusan Google Business Profile belum selesai — data masuk automatik selepas lulus + Refresh.",
    strategyHint_gbp_not_connected: "Sambungkan Google Business Profile di Dashboard → Google.",
    strategyHint_gbp_no_data: "Profil Perniagaan disambungkan — klik Refresh di Analitik → GBP.",
    strategyHint_funnel_no_data: "Belum ada prospek/tempahan direkodkan.",
    strategyHint_chat_no_data: "Belum ada data soalan belum berjawab.",
    strategyHint_error: "Data ini tidak dapat dibaca sekarang.",
    saveStaffNote: "Simpan nota kakitangan",
    promptOptional: "Arahan pilihan untuk AI (cth. fokus reels untuk pelanggan berdekatan)",
    aiGenerated: "Dijana AI",
    generatedOn: "Dijana",
    dateBackfilled: "tarikh diisi semula",
    staffNote: "Nota kakitangan",
    edit: "Edit",
    delete: "Padam",
    deleteStrategyAsk: "Padam strategi ini?",
    noStageDataYet: "Belum ada data untuk peringkat ini.",
    insightsOk: "Insights",
    refreshInsights: "Muat semula insights",
    scopeGranted: "diberikan",
    scopeNotGranted: "tidak diberikan",
    scopeUnknown: "belum disemak — Muat semula insights",
    insightsUnavailable: "Insights tidak tersedia",
    last28Days: "28 hari lepas",
    last30Days: "30 hari lepas",
    funnelEvent_AWARE: "Nampak tawaran kami",
    funnelEvent_ENGAGE: "Mula chat",
    funnelEvent_INTEREST: "Tanya rawatan",
    funnelEvent_BOOKING: "Minta tempahan",
    funnelEvent_CONVERTED: "Jadi pelanggan",
    funnelEvent_CONVERTED_CUSTOMERS: "Pelanggan converted",
    funnelEvent_STAMP_HOLDERS: "Pemegang kad setem",
    funnelEvent_REFERRAL_LEADS: "Lead sumber referral",
    funnelPopHint: "Lihat orang",
    funnelPopSearch: "Cari nama, saluran atau topik",
    funnelPopEmpty: "Belum ada orang direkod untuk ini.",
    funnelPopTotal: "orang/peristiwa",
    funnelPopPrev: "Sebelum",
    funnelPopNext: "Seterus",
    funnelAnonymous: "Pelawat tanpa nama",
    funnelOpenChat: "Buka chat",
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
    groupMarketing: "Pemasaran",
    connect: "Sambung",
    connected: "Disambung",
    disconnect: "Putuskan",
    disconnectAsk: "Putuskan akaun ini?",
    metaGuideTitle: "Sambung",
    metaGuideProfile: "Meta menyambung melalui profil Facebook peribadi yang menjadi admin Page dan portfolio perniagaan anda — bukan profil Page itu sendiri.",
    metaGuideSwitch: "Jika Facebook meminta anda bertukar akaun, tukar kepada profil admin peribadi itu, kemudian pilih portfolio perniagaan dan Page anda pada skrin Meta seterusnya. Itu laluan yang betul; Page anda dipilih selepas pertukaran.",
    metaGuidePick: "Jika anda mengurus beberapa Page, Antcore akan meminta anda memilih Page untuk disambung di sini.",
    metaGuideFeatureUnavailable: "Jika Meta menunjukkan Feature unavailable, sila hubungi sokongan Antcore, kemudian sambung semula.",
    metaGuideGrant: "Beri semua kebenaran yang Meta tunjukkan. Kebenaran kurang (cth. pages_messaging) bermakna mesej/komen tidak boleh disegerakkan — sambung semula dan beri kebenaran.",
    metaGuideVerify: "Selepas menyambung, semak saluran menunjukkan Disambung dengan nama Page/akaun anda. Log masuk tanpa Page dipilih belum dikira disambung.",
    metaGuideOpenSettings: "Buka Meta Business Settings",
    metaGuideOpenApps: "Buka Meta for Developers",
    metaGuideContinue: "Terus ke Meta",
    metaConnecting: "Menyambung ke Meta",
    metaConnectingHint: "Membuka log masuk Meta — sila tunggu dan jangan tutup tetingkap ini.",
    connectingGoogle: "Menyambung ke Google",
    googleCalendarExpired: "Sambungan Google Calendar telah tamat — sambung semula Google Calendar untuk menyambung penyegerakan.",
    googleCalendarLastSync: "Terakhir disegerakkan",
    googleCalendarTestingNote: "Semasa pengesahan Google masih belum selesai (mod Testing), Google menamatkan sambungan selepas kira-kira 7 hari. Menyambung semula memulihkan penyegerakan; tempahan dalam AntcoreAI tidak terjejas.",
    googleCalendarSyncFailed: "Penyegerakan Google Calendar gagal — cuba Sync now, atau sambung semula Google Calendar jika berterusan.",
    reconnectGoogleCalendar: "Sambung semula Google Calendar",
    googleConnectingHint: "Selesaikan log masuk dalam popup Google — ini dikemas kini secara automatik apabila ditutup.",
    connectPopupBlocked: "Popup disekat — benarkan popup untuk antcore.ai, kemudian cuba lagi.",
    metaConnectFailed: "Tidak dapat membuka log masuk Meta.",
    metaPickTitle: "Pilih Page",
    metaPickBody: "Meta mengembalikan beberapa Page untuk log masuk ini. Pilih Page untuk disambung kepada syarikat ini.",
    metaPickEmpty: "Tiada Page dikembalikan. Klik Sambung semula dan pilih perniagaan serta Page anda dalam Meta.",
    metaPickFailed: "Pilihan Page telah tamat. Klik Sambung semula.",
    metaPickTimeout: "Ini mengambil masa lebih lama daripada biasa. Page anda mungkin sudah bersambung — tutup ini, segarkan Dashboard untuk semak, atau klik Sambung semula.",
    metaSaving: "Menyimpan sambungan — penyegerakan diteruskan di latar belakang",
    telegramToken: "Token bot",
    telegramWhy: "Setiap syarikat guna bot Telegram sendiri. Token ini memberitahu Antcore bot mana yang perlu dibalas.",
    telegramHow: "Dalam Telegram, buka @BotFather, hantar /newbot, namakan bot, kemudian salin token yang diberikan.",
    telegramAfter: "Tampal di sini dan simpan. Mesej pelanggan kepada bot itu dibalas oleh chatbot syarikat ini.",
    crmNote: "Sistem ini tidak disambung.",
    funnelSubtitle: "Enjin strategi corong penuh berkuasa AI. Logik khusus industri untuk setiap peringkat.",
    funnelIntro: "Kecantikan & kesejahteraan ialah demo yang dimuat. Templat lain menyimpan pilihan dan tidak menambah strategi atau harga.",
    socialIntro: "Facebook dan Instagram dijadualkan. TikTok, XHS, LinkedIn, YouTube Shorts, Google Business, dan Telegram disimpan dan tidak dihantar.",
    notSent: "Tidak dihantar",
    notSentDetail: "Tidak dihantar. Tiada kunci pembekal disimpan, jadi rangkaian ini tidak dipanggil.",
    marketIntro: "Pakar sebenar yang diluluskan admin sahaja. Pakar mendaftar di /expert dan disenaraikan selepas kelulusan.",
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
    createVideo: "Cipta kerja video",
    videoJobs: "Kerja video",
    videoNote: "Sambungkan kunci video platform, tetapkan Video generation kepada enjin, kemudian cipta kerja.",
    voiceJobs: "Kerja suara",
    voiceTitle: "Tajuk suara",
    voicePrompt: "Skrip untuk ditutur",
    createVoice: "Simpan kerja suara",
    voiceNote: "Sambungkan kunci suara platform, tetapkan Voice & audio, kemudian cipta kerja suara.",
    socialTabPosts: "Siaran",
    socialTabComments: "Komen",
    socialTabAutomation: "Automasi",
    engineJobsMoved: "Kerja video dan kerja suara ialah tab dalam Penerbit sosial.",
    refreshJob: "Segar semula",
    jobPosted: "disiar",
    jobPending: "menunggu",
    jobFailed: "gagal",
    jobColTitle: "Tajuk",
    jobColPrompt: "Arahan",
    jobColStatus: "Status",
    jobColDetails: "Butiran",
    openVideo: "Buka video",
    openAudio: "Buka audio",
    oneCommand: "Satu arahan",
    oneCommandHint: "15s video and post Monday to Wednesday",
    oneCommandRun: "Jalankan",
    crmInbox: "Peti masuk WhatsApp",
    crmInboxIntro: "Pelanggan mesej nombor klinik. Staf balas di sini melalui nombor Meta yang sama. Bot berhenti semasa serahan.",
    crmIntegration: "Integrasi CRM",
    selectLead: "Pilih prospek",
    replyPlaceholder: "Balas sebagai klinik (nombor WhatsApp sama)",
    resumeBot: "Sambung semula bot",
    handoverBadge: "Serahan",
    pendingBookingsBadge: "Tempahan menunggu",
    handoverStays: "Sembang ini kekal dengan staf sehingga Sambung semula bot.",
    bookedChip: "Ditempah",
    stampCard: "Kad setem",
    stampEvent: "Acara",
    stampGoal: "Setem",
    stampMonth: "Bulan",
    stampAdd: "Tambah",
    stampAddCard: "Tambah kad setem",
    stampCardAdded: "Kad setem ditambah",
    stampStampAdded: "Setem ditambah",
    applyStamp: "Guna kad setem",
    viewStamp: "Lihat kad setem",
    stampActive: "Kad setem aktif",
    stampCardHistory: "Sejarah kad setem",
    stampNoActive: "Tiada kad setem aktif.",
    stampNoHistory: "Belum ada sejarah kad setem.",
    stampRedeemedOn: "Ditebus pada",
    stampSwipe: "Skrol atau leret ke tepi untuk kad lain",
    stampMoreCards: "Kad lain",
    stampReward: "Ganjaran",
    stampStatus: "Status",
    stampReadyToRedeem: "Sedia ditebus",
    stampToGo: "{n} setem lagi",
    stampPrevCard: "Kad setem sebelumnya",
    stampNextCard: "Kad setem seterusnya",
    stampAlreadyActive: "Sudah aktif",
    stampRemove: "Buang",
    stampRemoveCard: "Buang kad",
    stampRemoveConfirm: "Buang kad setem {name} untuk pelanggan ini? Ia akan hilang daripada kad aktif. Sejarah kad setem tidak boleh dibuang.",
    stampCardRemoved: "Kad setem dibuang",
    stampNoActiveHint: "Tekan + Tambah kad setem di atas dan ia akan muncul di sini.",
    stampNoEvent: "Belum ada acara setem.",
    stampCustomerEmpty: "Pelanggan ini tiada acara setem.",
    promoExpired: "Tamat tempoh",
    promoCategory: "Kategori",
    promoBirthday: "Promosi hari jadi",
    promoGeneral: "Promosi am",
    promoStamp: "Promosi kad setem",
    promoOther: "Lain-lain",
    addStamp: "Tambah setem",
    redeemStamp: "Tebus",
    stampClaimed: "Dituntut",
    stampHistory: "Sejarah setem",
    stampClaimHistory: "Sejarah tuntutan",
    stampRedeemed: "Ditebus",
    stampChop: "Setem",
    phoneBook: "Tempah daripada panggilan",
    phoneCaller: "Nombor pemanggil",
    phoneTranscript: "Apa yang dikatakan",
    promotions: "Acara promosi",
    promoTitle: "Tajuk",
    promoDetails: "Butiran",
    promoDescription: "Penerangan",
    promoRemarks: "Catatan",
    promoRemarksHint: "Disimpan pada promosi. Tidak dihantar kepada pelanggan.",
    promoScheduleBox: "Jadual?",
    promoDateRequired: "Pilih tarikh mula dan tarikh tamat.",
    promoStartRequired: "Pilih tarikh mula.",
    promoStartFuture: "Tarikh mula mestilah tarikh akan datang.",
    promoEndFuture: "Tarikh tamat mestilah tarikh akan datang.",
    promoDateFuture: "Tarikh mula dan tamat mestilah tarikh akan datang.",
    promoDateOrder: "Tarikh tamat mestilah selepas tarikh mula.",
    promoEdit: "Sunting",
    promoEditTitle: "Sunting acara promosi",
    promoAddSchedule: "Tambah acara promosi dan jadual",
    promoStarts: "Mula",
    promoEnds: "Tamat",
    addPromo: "Tambah acara promosi",
    deactivate: "Nyahaktif",
    noLeads: "Tiada prospek lagi.",
    leadType: "Jenis",
    tags: "Tag",
    intakeIntro: "Bila pelanggan berminat atau mahu tempah, bot tanya soalan ini di WhatsApp mengikut turutan ini. Setiap jawapan disimpan pada rekod pelanggan itu.",
    questionsTitle: "Soalan",
    handoverTitle: "Peraturan serahan kepada manusia",
    questionLabel: "Soalan yang ditanya di WhatsApp",
    required: "Wajib",
    phrases: "Frasa, dipisah dengan koma",
    medical: "Perubatan",
    addRow: "Tambah",
    deleteSelected: "Padam yang dipilih",
    selectRecordToDelete: "Sila pilih rekod untuk dipadam",
    selectRecordToDeactivate: "Sila pilih rekod untuk dinyahaktifkan",
    moveUp: "Naik",
    moveDown: "Turun",
    saved: "Disimpan",
    answers: "Jawapan disimpan",
    knowledgeIntro: "Tambah fakta terkini untuk syarikat ini. Nota yang ditaip dan teks dalam PDF, fail Word, atau foto disimpan dalam pangkalan pengetahuan. Fail asal disimpan supaya anda boleh memuat turunnya kemudian.",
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
    knowledgeDelete: "Padam",
    knowledgeDownload: "Muat turun",
    knowledgeBadgeText: "TEXT",
    knowledgeBadgeFile: "FILE",
    knowledgeExtracting: "EXTRACTING",
    knowledgeFailed: "FAILED",
    knowledgeChunk: "{n} bahagian",
    knowledgeChunks: "{n} bahagian",
    knowledgeAdded: "ditambah {date}",
    knowledgeColType: "Jenis",
    knowledgeColStatus: "Status",
    knowledgeColDetails: "Butiran",
    knowledgeColChunks: "Cebisan",
    knowledgeColDate: "Tarikh ditambah",
    knowledgeNewest: "Terbaru dahulu",
    knowledgeOldest: "Terlama dahulu",
    knowledgeParts: "{n} bahagian",
    knowledgeShow: "Tunjuk semua",
    knowledgeHide: "Tunjuk kurang",
    knowledgeSelectAll: "Pilih semua",
    knowledgeCount: "{n} daripada {max} disertakan",
    knowledgeCountPaid: "{n} disimpan · VIP",
    knowledgeSubscribe: "Naik taraf pelan",
    knowledgeLimit: "Langgan lagi. Pangkalan pengetahuan ini sudah penuh.",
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
    crmTagsDragHint: "Seret pemegang untuk tukar susunan tag.",
    promoSchedule: "Acara promosi",
    campaigns: "Kempen WhatsApp",
    ads: "Urus iklan",
    adsPageTitle: "Urus iklan",
    adsPageIntro: "Cipta, edit, jeda dan sambung iklan Facebook dan Instagram anda. Iklan baharu bermula dijeda — tiada perbelanjaan sehingga anda sahkan.", adsCreateButton: "Cipta iklan", adsAccountLabel: "Akaun iklan",adsDetailOverview:"Gambaran prestasi",adsDetailRange:"Julat tarikh",adsDetailLoading:"Memuatkan…",adsDetailVideoPlays:"Mainan video",adsDetailAvgPlay:"Purata masa main",adsDetailHook:"Kadar hook",adsDetailHold:"Kadar hold",adsDetailWatch:"Masa ditonton",adsDetailDailySpend:"Jumlah dibelanjakan ikut hari",adsDetailNoDaily:"Tiada data harian untuk julat tarikh ini.",adsDetailActivity:"Sejarah aktiviti",adsDetailNoActivity:"Tiada sejarah aktiviti daripada Meta untuk item ini.", adsConnectNote: "Sambungkan Facebook untuk urus iklan di sini.", adsConnectButton: "Sambung Facebook", adsCreateNote: "Kempen baharu anda bermula dijeda. Tiada perbelanjaan sehingga anda sahkan.", adsResultsNote: "Keputusan: 30 hari lepas", adsColName: "Nama", adsColStatus: "Status", adsColBudget: "Bajet", adsColSchedule: "Jadual", adsColResults: "Keputusan", adsColSpend: "Perbelanjaan", adsColImpressions: "Impresi", adsColClicks: "Klik", adsColActions: "Tindakan", adsDuplicate: "Salin", adsEmpty: "Tiada apa-apa lagi di sini.", adsPerDay: "/hari", adsSearch: "Cari ikut nama", adsColumns: "Lajur", adsColOnOff: "Hidup / Mati", adsColDelivery: "Penghantaran", adsColReach: "Capaian", adsColFrequency: "Kekerapan", adsColCostPerResult: "Kos setiap keputusan", adsColAmountSpent: "Jumlah dibelanjakan", adsColEnds: "Tamat", adsColCpm: "CPM", adsColLinkClicks: "Klik pautan", adsColShopClicks: "Klik kedai", adsColCpcLink: "CPC (kos setiap klik pautan)", adsColCtrLink: "CTR (kadar klik pautan)", adsColClicksAll: "Klik (semua)", adsColCostPerClick: "Kos setiap klik", adsColLandingPageViews: "Tontonan halaman pendaratan", adsWizTabNew: "Cipta kempen baharu", adsWizTabExisting: "Set iklan atau iklan baharu", adsWizBuyingType: "Jenis pembelian", adsWizAuction: "Lelongan", adsWizAuctionDesc: "Cara biasa membeli iklan. Anda tetapkan bajet dan Meta cari audiens terbaik.", adsWizObjective: "Objektif", adsWizObjAwareness: "Kesedaran", adsWizObjAwarenessDesc: "Tunjukkan iklan anda kepada seramai mungkin orang.", adsWizObjTraffic: "Trafik", adsWizObjTrafficDesc: "Hantar orang ke laman web atau WhatsApp anda.", adsWizObjEngagement: "Penglibatan", adsWizObjEngagementDesc: "Dapatkan lebih banyak suka, komen, kongsi dan mesej.", adsWizObjLeads: "Leads", adsWizObjLeadsDesc: "Kumpul pertanyaan daripada orang yang berminat dengan tawaran anda.", adsWizObjApp: "Promosi aplikasi", adsWizObjAppDesc: "Dapatkan lebih ramai orang memasang atau menggunakan aplikasi anda.", adsWizObjSales: "Jualan", adsWizObjSalesDesc: "Cari orang yang berkemungkinan membeli daripada anda.", adsWizStepCampaign: "Kempen", adsWizStepAdset: "Set iklan", adsWizStepAd: "Iklan", adsWizStepReview: "Semak", adsWizChooseCampaign: "Pilih kempen", adsWizChooseAdset: "Pilih set iklan (pilihan)", adsWizNewAdset: "Cipta set iklan baharu", adsWizAdsetName: "Nama set iklan", adsWizLocation: "Lokasi", adsWizAgeFrom: "Umur dari", adsWizAgeTo: "Umur hingga", adsWizGender: "Jantina", adsWizGenderAll: "Semua", adsWizGenderFemale: "Wanita", adsWizGenderMale: "Lelaki", adsWizPlacements: "Penempatan", adsWizUsingAdset: "Menggunakan set iklan yang anda pilih. Audiens dan jadual kekal seperti sedia ada.", adsWizAdName: "Nama iklan", adsWizAdText: "Teks iklan", adsWizHeadline: "Tajuk", adsWizCta: "Butang", adsWizCtaLearnMore: "Ketahui lagi", adsWizCtaShopNow: "Beli sekarang", adsWizCtaSignUp: "Daftar", adsWizCtaSendMessage: "Hantar mesej", adsWizWhatsapp: "Nombor WhatsApp", adsWizLink: "Pautan laman web", adsWizReviewNote: "Semuanya dicipta dalam keadaan dijeda. Tiada perbelanjaan sehingga anda hidupkan dan sahkan.", adsWizBack: "Kembali", adsWizContinue: "Teruskan", adsWizCreatePaused: "Cipta (dijeda)", adsWizBudgetType: "Jenis bajet", adsWizDailyBudget: "Bajet harian", adsWizLifetimeBudget: "Bajet sepanjang hayat (perlu tarikh tamat)", adsWizInterests: "Minat (pilihan)", adsWizInterestsHint: "Cari minat, cth. penjagaan kulit, kecergasan", adsWizDestination: "Ke mana orang patut pergi?", adsWizDestWebsite: "Laman web", adsWizDestPage: "Halaman Facebook", adsWizDestLeadForm: "Borang lead", adsWizSalesNote: "Iklan jualan perlukan destinasi laman web atau WhatsApp supaya orang boleh membeli atau bertanya.", adsWizAppNote: "Promosi aplikasi perlukan pautan stor aplikasi sebagai destinasi laman web sehingga aplikasi anda disambungkan dalam Meta.", adsWizExistingPost: "Guna pos sedia ada (pilihan)", adsWizNewCreative: "Tulis iklan baharu", adsWizImage: "Imej iklan (pilihan)", adsWizUploading: "Memuat naik imej…", adsWizNoLeadForm: "Tiada borang lead dijumpai. Cipta satu dalam Meta dahulu, kemudian kembali.", adsWizPreview: "Pratonton", adsWizSponsored: "Ditaja", adsWizUpdateAudience: "Kemas kini audiens (lokasi, umur, jantina, penempatan)", adsOngoing: "Berterusan", adsUsingAdsetBudget: "Guna bajet set iklan", adsSelected: "dipilih", adsSelectAll: "Pilih semua", adsNoMatch: "Tiada iklan sepadan dengan carian anda.", adsBulkEditNote: "Tetapkan bajet harian yang sama untuk semua yang dipilih.", adsBulkFailed: "tidak dapat dikemas kini. Sila cuba lagi.", adsRangeToday: "Hari ini", adsRangeYesterday: "Semalam", adsRange7: "7 hari lepas", adsRange30: "30 hari lepas", adsRange90: "90 hari lepas", adsRangeThisMonth: "Bulan ini", adsRangeLastMonth: "Bulan lepas", adsDeliveryActive: "Aktif", adsDeliveryOff: "Mati", adsDeliveryReview: "Dalam semakan", adsDeliveryIssue: "Ada masalah", adsDeliveryDisapproved: "Tidak diluluskan", adsResultLeads: "Leads", adsResultMessaging: "Perbualan mesej", adsResultLinkClicks: "Klik pautan", adsResultPurchases: "Pembelian", adsResultRegistrations: "Pendaftaran", adsResultViews: "Tontonan video", adsResultEngagement: "Penglibatan",
    analyticsAdsManageInMarketing: "Urus iklan dalam Pemasaran",
    campaignsShort: "Kempen",
    createCampaign: "Cipta kempen",
    calendar: "Kalendar tempahan",
    catalog: "Katalog",
    catalogHint: "Jenis perniagaan (Servis / Runcit / Hibrid), menu servis, produk dan pesanan — satu tempat dalam Katalog.",
    branches: "Cawangan",
    promoScheduleIntro: "Hantar promosi yang disahkan pada nombor WhatsApp klinik. Pilih hari setiap bulan, tempoh tersuai, satu tarikh, atau padanan minat.",
    promoSchedulePick: "Acara promosi",
    promoScheduleMode: "Bila hendak hantar",
    promoScheduleMonthly: "Setiap bulan",
    promoScheduleEvery: "Setiap N hari",
    promoScheduleOnce: "Tarikh tertentu",
    promoScheduleInterest: "Padanan minat",
    promoScheduleBirthday: "Bulan hari lahir",
    promoScheduleBirthdayHint: "Dihantar sekali bulan ini kepada pelanggan yang hari lahirnya pada bulan ini. IC Malaysia mengisi bulan itu daripada enam digit pertama.",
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
    promoScheduleNone: "Belum ada acara promosi.",
    promoScheduleLast: "Larian terakhir",
    promoSent: "Promosi",
    reminderSent: "Peringatan",
    bookings: "Tempahan",
    bookingEmpty: "Tiada tempahan lagi.",
    bookingConfirm: "Sahkan",
    bookingReject: "Tolak",
    bookingConfirmed: "Disahkan",
    bookingRejected: "Ditolak",
    bookingWaiting: "Menunggu pasukan",
    bookingExpired: "Tamat tempoh",
    bookingConfirmedNote: "Disahkan. Pelanggan telah dimaklumkan dalam chat yang sama.",
    bookingRejectedNote: "Ditolak. Pelanggan telah dimaklumkan dalam chat yang sama.",
    bookingName: "Nama",
    bookingContact: "Kenalan",
    bookingIc: "IC",
    icShow: "Tunjuk",
    icHide: "Sembunyi",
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
    searchUsername: "Cari nama pengguna atau kontak",
    filterAll: "Semua",
    clearFilter: "Kosongkan",
    noSessionsMatch: "Tiada sesi sepadan dengan penapis ini.",
    capturedData: "Data ditangkap",
    cacheHit: "Padanan cache",
    deliveryFailed: "Tidak dihantar",
    deliveryMock: "Tidak dihantar — mock Meta hidup",
    deliveryRetry: "Cuba hantar semula",
    deliveryDelivered: "Dihantar ✓",
    deliveryRead: "Dibaca ✓✓",
    rateGood: "Balasan baik",
    rateBad: "Balasan buruk",
    rateReasonModel: "Isu model",
    rateReasonKnowledge: "Pengetahuan / RAG",
    rateKnowledgeOnly: "Disimpan sebagai isu pengetahuan — laluan model tidak diubah. Kemas kini pangkalan pengetahuan / dokumen RAG.",
    rateModelScored: "Dikira untuk laluan model",
    noConversations: "Belum ada perbualan.",
    handedToHuman: "diserahkan kepada manusia",
    conversationReply: "Balas pelanggan",
    conversationSend: "Hantar",
    conversationHandOver: "Serah kepada manusia",
    conversationHandBack: "Serah balik kepada bot",
    conversationReplying: "Menghantar",
    conversationAgent: "Ejen",
    conversationNoAgent: "Tiada ejen",
    conversationChooseAgent: "Pilih ejen",
    conversationGenerate: "Jana balasan",
    conversationGenerating: "Menjana",
    conversationInterest: "Minat rawatan",
    conversationTime: "Masa pilihan",
    totalLeads: "Jumlah prospek",
    dashView: "Lihat",
    dashDetailEmpty: "Belum ada apa-apa di sini.",
    dashOpenCrm: "Buka CRM",
    dashOpenChat: "Buka sembang",
    dashOpenSocial: "Buka Social Publisher",
    dashOpenPromo: "Buka Promo event",
    dashOpenBilling: "Buka Settings & Billing",
    dashOpenBookings: "Buka Booking requests",
    dashLoading: "Memuatkan…",
    conversion: "Penukaran",
    conversionBasis: "Yang bertukar / prospek",
    aiToday: "Tindakan AI hari ini",
    todayOps: "Hari ini",
    todayZone: "Asia/Kuala Lumpur",
    todayBookings: "Tempahan hari ini",
    todayHandovers: "Serahan terbuka",
    todayHandoverHint: "Masih terbuka",
    todayPosts: "Siaran dijadualkan hari ini",
    todayVideos: "Kerja video hari ini",
    todayStamps: "Setem hari ini",
    todayAi: "Balasan AI hari ini",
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
    tokenUsageTitle: "Penggunaan token",
    tokenUsageSubtitle: "Balasan bot, cache dan anggaran kos (Asia/Kuala_Lumpur)",
    tokenUsagePerReply: "Token / balasan",
    tokenUsageToday: "Hari ini",
    tokenUsageTotal: "Jumlah token",
    tokenUsageReplies: "balasan",
    tokenUsageCache: "Cache hit",
    tokenUsageDeterministic: "tanpa LLM",
    tokenUsageCost: "Anggaran kos",
    tokenUsageClarifyHandover: "Penjelasan / serah tangan",
    tokenUsageByIntent: "Ikut niat",
    tokenUsageByModel: "Ikut model",
    tokenUsageAlert: "Penggunaan token hari ini melebihi 30% purata 7 hari — semak lonjakan.",
    tokenUsageEstimateNote: "Kos ialah anggaran harga setiap penyedia yang boleh dikonfigurasi, bukan bil.",
    tokenUsageRerankTitle: "Rerank (soalan kompleks sahaja)",
    tokenUsageRerankAuxiliary: "Tambahan · anggaran · tidak termasuk token/kos LLM",
    tokenUsageRerankEnabled: "Rerank diaktifkan",
    tokenUsageRerankDisabled: "Rerank belum dikonfigurasi",
    tokenUsageRerankZeroNote: "0 panggilan bermakna tiada balasan kompleks atau keyakinan rendah mencetuskan rerank dalam tempoh ini — balasan mudah melangkauinya. Pengukuran bermula 27 Dis 2026; balasan lama menunjukkan 0.",
    analyticsAdNote: "Teraan dan klik kekal 0 sehingga akaun iklan disambung.",
    analyticsTrend: "Trend hasil bulanan",
    analyticsWeekly: "Mingguan",
    analyticsMonthly: "Bulanan",
    analyticsQuarterly: "Suku tahun",
    analyticsNoRevenue: "Tiada hasil disimpan untuk tempoh ini.",
    analyticsReports: "Laporan dijana AI",
    analyticsNoReports: "Tiada laporan disimpan lagi.",
    analyticsReportsExplain: "Laporan pemilik daripada data sebenar SEO, GEO, Profil Perniagaan, sosial, iklan, funnel dan chat anda. Dijana automatik setiap Isnin 8 pagi.",
    analyticsReportGenerate: "Jana laporan",
    analyticsReportGenerating: "Menjana laporan…",
    analyticsReportOpen: "Buka",
    analyticsReportDelete: "Padam",
    analyticsReportDeleteAsk: "Padam laporan ini?",
    analyticsReportWeekly: "Auto mingguan",
    analyticsReport: "Laporan",
    analyticsDownload: "Muat turun",
    analyticsSeo: "Prestasi SEO Google",
    analyticsGeo: "GEO — Keterlihatan AI",
    analyticsGeoScore: "Skor keterlihatan AI",
    analyticsGeoNoData: "Belum ada semakan GEO direkod — skor muncul selepas pasukan anda merekod semakan sebenar ChatGPT / Gemini / Perplexity. Tiada data direka.",
    analyticsGeoMention: "Kadar sebutan",
    analyticsGeoCitation: "Kadar petikan",
    analyticsGeoQueries: "Pertanyaan dijejak",
    analyticsGeoReadiness: "Kesediaan entiti / FAQ / skema",
    analyticsGeoRecommendations: "Cadangan",
    analyticsGeoAddCheck: "Rekod semakan",
    analyticsGeoImport: "Import CSV",
    analyticsGeoQueryPlaceholder: "Pertanyaan ditanya, cth klinik terbaik di KL",
    analyticsGeoMentioned: "Disebut",
    analyticsGeoCited: "Dipetik (pautan sumber)",
    analyticsGeoSave: "Simpan semakan",
    analyticsGeoCsvHint: "Baris CSV: engine,query,mentioned,cited,position,sourceUrl",
    analyticsGeoAuto: "Semakan automatik (API)",
    analyticsGeoAutoNote: "Antcore bertanya API ChatGPT / Gemini / Perplexity dan carian You.com Malaysia pertanyaan dijejak anda dan merekod disebut/dipetik/rank daripada hasil sebenar (model + tarikh ditunjuk). Jawapan API boleh berbeza daripada aplikasi pengguna — semakan manual kekal rujukan utama. Hasil You.com dicache setiap minggu; kredit percuma luput 60–90 hari selepas daftar, tuntut hanya bila sedia guna.",
    analyticsGeoYouCom: "Carian You.com Malaysia",
    analyticsGeoMentionedShort: "disebut",
    analyticsGeoCitedShort: "dipetik",
    analyticsGeoBestRank: "rank terbaik",
    analyticsGeoCompetitors: "Pesaing dirank",
    analyticsGeoRunNow: "Jalankan semakan sekarang",
    analyticsGeoRunning: "Menjalankan semakan…",
    analyticsGeoRunningHint: "panggilan AI — mungkin ambil masa seminit, sila tunggu",
    analyticsGeoRerunConfirm: "Semakan GEO sudah dijalankan hari ini. Jalankan semula sekarang?",
    analyticsGeoSavingQueries: "Menyimpan…",
    analyticsGeoLastRun: "Larian terakhir",
    analyticsGeoTrackedQueries: "Pertanyaan dijejak (satu setiap baris, maks 10)",
    analyticsGeoSaveQueries: "Simpan pertanyaan",
    analyticsGeoWeekly: "Jalankan setiap minggu automatik (Isnin 12 tengah malam)",
    analyticsGeoTrend: "Trend sebutan (mengikut minggu)",
    telemetry: "Log telemetri",
    telemetryTitle: "Log telemetri",
    telemetryIntro: "RQI dan RPO ialah API kita. HTTP_REQ dan HTTP_RES ialah panggilan ke API luar. Nama operasi ialah nama API.",
    telemetryEmpty: "Belum ada entri telemetri.",
    telemetryLoadingMore: "Memuatkan lagi…",
    telemetryFilters: "Penapis",
    telemetryCompany: "Syarikat",
    telemetryCompanyPlaceholder: "Tapis syarikat (semua jika kosong)",
    telemetryAllCompanies: "Semua syarikat",
    telemetryEventType: "Jenis peristiwa",
    telemetryModule: "Modul",
    telemetryWhen: "Masa",
    telemetryAction: "Tindakan",
    telemetryActor: "Pelaku",
    telemetryResource: "Sumber",
    telemetryMethod: "Kaedah",
    telemetryStatus: "Status",
    telemetryDetail: "Butiran",
    telemetrySummary: "Ringkasan",
    telemetrySummaryHint: "Senarai ringkas — klik baris untuk butiran payload.",
    telemetryOpenDetail: "Buka butiran",
    telemetryDetailTitle: "Butiran telemetri",
    telemetryOperation: "Operasi",
    telemetryPayload: "Payload",
    telemetryId: "Id",
    telemetryMessageId: "Id mesej",
    telemetryDeviceIp: "IP peranti",
    telemetryErrorCode: "Kod ralat",
    telemetryErrorReason: "Sebab ralat",
    telemetryErrorSource: "Sumber ralat",
    telemetryAll: "Semua",
    telemetryUsername: "Nama pengguna",
    telemetryUsernamePlaceholder: "Tapis nama pengguna",
    telemetryFrom: "Mula",
    telemetryTo: "Tamat",
    analyticsSeoOff: "Google Search Console tidak disambung.",
    analyticsConnectGoogle: "Sambung Google",
    analyticsReconnectGoogle: "Sambung semula",
    analyticsDisconnectGoogle: "Putuskan",
    analyticsGoogleConnected: "Google disambung",
    analyticsConnectedAs: "Disambung sebagai",
    googleIntegrationSubtitle: "Sambungan Google asal (Search Console dan YouTube baca sahaja). SEO dan Profil Perniagaan dalam Analitik kini ada sambungan sendiri.",
    googleCalendarTitle: "Google Calendar",
    googleBusinessSeoTitle: "Google Business + SEO",
    googleCalendarSubtitle: "Tempahan disegerakkan ke Google Calendar",
    googleBusinessSeoSubtitle: "Search Console (SEO) · Profil Perniagaan",
    googleCalendarPanelSubtitle: "Sambungkan Google Calendar supaya tempahan disahkan muncul di sana dan masa sibuk menyekat tempahan baharu. Ini tidak mengubah Google Business + SEO.",
    googleBusinessSeoPanelSubtitle: "Sambungkan Search Console dan Profil Perniagaan bersama untuk SEO dan senarai Maps/Search anda. Ini tidak mengubah Google Calendar.",
    googleConnectCalendar: "Sambung Google Calendar",
    googleConnectBusinessSeo: "Sambung Google Business + SEO",
    googleReconnectCalendar: "Sambung semula Google Calendar",
    googleReconnectBusinessSeo: "Sambung semula Google Business + SEO",
    googleCalendarDisconnectConfirm: "Putuskan Google Calendar? Google Business + SEO kekal disambung.",
    googleBusinessSeoDisconnectConfirm: "Putuskan Google Business + SEO? Google Calendar kekal disambung.",
    googleGroupTestingNote: "Semasa pengesahan Google belum selesai (mod Testing), Google menamatkan sambungan selepas kira-kira 7 hari. Menyambung semula kad ini hanya memulihkan kad ini; kad Google yang satu lagi tidak terjejas.",
    googleFeatureCalendar: "Kalendar tempahan",
    googleFeatureCalendarDesc: "Hantar tempahan disahkan ke Google Calendar dan sekat masa sibuk.",
    googleFeatureSeo: "Search Console (SEO)",
    googleFeatureSeoDesc: "Prestasi laman web dalam Google Search untuk SEO Analitik.",
    googleFeatureGbp: "Profil Perniagaan",
    googleFeatureGbpDesc: "Penarafan, ulasan, tontonan dan panggilan senarai Maps/Search.",
    googleNeedsReconnect: "Perlu sambung semula",
    googleManageInDashboard: "Urus di Dashboard",
    reconnect: "Sambung semula",
    googleViewStatus: "Lihat status",
    googleNotConfigured: "Sambungan Google belum disediakan di pelayan.",
    manageConnection: "Urus sambungan",
    googleLegacySource: "sambungan lama",
    googleConnectFailed: "Sambungan Google tidak dapat dikemas kini \u2014 hanya pemilik/admin syarikat boleh menguruskannya.",
    analyticsAccountUnknown: "Disambung — akaun tidak diketahui. Sambung semula untuk tunjuk akaun Google yang mana.",
    analyticsSeoExplain: "SEO = prestasi laman web anda dalam Google Search: klik, paparan, CTR, kedudukan purata dan kata carian/halaman teratas, dari Google Search Console, dikemas kini setiap hari pada 12 tengah malam.",
    analyticsGbpExplain: "Penyenaraian perniagaan Google Maps/Search anda: penilaian, ulasan, tontonan, panggilan, permintaan arah dan kata kunci carian teratas. Dikemas kini setiap hari pada 12 tengah malam.",
    analyticsGeoExplain: "GEO = sama ada pembantu AI (ChatGPT, Gemini, Perplexity) menyebut dan memetik perniagaan anda — berasingan daripada SEO Google Search.",
    analyticsSocialTitle: "Insights Sosial — Facebook & Instagram",
    analyticsSocialExplain: "Views, follows, interaksi dan lawatan 30 hari terakhir berbanding 30 hari sebelumnya, dari Meta. Dikemas kini setiap hari pada 12 tengah malam.",
    analyticsSocialRefresh: "Refresh",
    analyticsSocialConnected: "Disambungkan",
    analyticsSocialNotConnected: "Belum disambungkan",
    analyticsSocialHistorical: "Belum disambungkan · data sejarah",
    analyticsSocialSynced: "Disegerakkan",
    analyticsSocialFollowers: "Followers",
    analyticsSocialPermissionMissing: "Sesetengah nombor tiada — sambung semula Facebook dan benarkan semua yang Meta minta.",
    analyticsSocialNoData: "Insights belum disegerakkan — klik Refresh.",
    analyticsSocialConnectHint: "Sambungkan Facebook (Instagram disambungkan bersama) untuk segerakkan insights.",
    analyticsSocialPrev30: "30h sebelum",
    analyticsSocialTrend: "Trend views (30h)",
    analyticsSocialNoTrend: "Trend harian belum ada — klik Refresh.",
    analyticsSocialAudience: "Audiens", analyticsSocialGender: "Jantina", analyticsSocialAge: "Umur",
    analyticsSocialWomen: "Wanita", analyticsSocialMen: "Lelaki",
    analyticsSocialTopCities: "Bandar teratas", analyticsSocialTopCountries: "Negara teratas",
    analyticsSocialTopPosts: "Pos & story teratas (30h)", analyticsSocialViews: "Views",
    analyticsSocialReach: "Reach", analyticsSocialInteractions: "Interaksi",
    analyticsSocialClicks: "Klik", analyticsSocialSaved: "Disimpan", analyticsSocialShares: "Kongsi",
    analyticsSocialReplies: "Balasan", analyticsSocialOpenPost: "Buka pos",
    analyticsSocialStoryExpired: "Story tamat · insights disimpan",
    analyticsSocialStale: "Snapshot terakhir", analyticsSocialSyncing: "Menyegerakkan…",
    analyticsSocialViewsBreakdown: "Pecahan views", analyticsSocialOrganic: "Dari organik",
    analyticsSocialAds: "Dari iklan", analyticsSocialViewsBreakdownUnavailable: "Meta belum memulangkan pecahan organik vs iklan untuk Page ini. Jumlah views di atas masih merangkumi kedua-duanya.", analyticsSocialViewsBreakdownTotalNote: "Jumlah 30 hari dari Meta; pecahan harian tidak dipulangkan.", analyticsSocialPartialSync: "Sesetengah metrik pilihan tidak tersedia dari Meta buat masa ini; angka yang ditunjukkan adalah terkini.", analyticsSocialViewsBreakdownPostsNote: "Dari pos diterbitkan dalam 30 hari lepas (views seumur hidup); Meta tidak memulangkan pecahan peringkat Page.", analyticsSocialWatchTime: "Masa tontonan",
    analyticsSocial3sViews: "Views video 3 saat", analyticsSocialFormats: "Format kandungan teratas",
    analyticsSocialPublished: "diterbitkan", analyticsSocialFormatNote: "Daripada pos yang disegerakkan dalam 30 hari lepas.",
    analyticsSocialSyncTimeout: "Penyegerakan mengambil masa lebih lama — ia diteruskan di latar; buka semula Analytics sebentar lagi.",
    analyticsSocialPostEngagements: "Penglibatan pos", analyticsSocialEngagementsNote: "Termasuk klik & mainan video; berbeza dari interaksi kandungan Suite",
    analyticsSocialLinkClicks: "Klik pautan", analyticsSocialLinkClicksNote: "Pos diterbitkan 30h lepas, seumur hidup",
    analyticsSocialViewers28: "Penonton unik 28 hari", analyticsSocialViewersPeriod: "Penonton unik dalam tempoh",
    analyticsSocialViewersDailySum: "Penonton unik harian dijumlahkan — refresh untuk unik tempoh",
    analyticsSocialContacts: "Kenalan mesej", analyticsSocialNewContacts: "Kenalan baharu",
    analyticsSocialNewContactsCard: "Kenalan mesej baharu", analyticsSocialMessageOrders: "Pesanan dari mesej",
    analyticsSocialContactsWithOrders: "Kenalan dengan pesanan", analyticsSocialMessagingConnections: "Orang yang boleh dimesej",
    analyticsSocialContactsNote: "Sesetengah nombor kenalan hanya tersedia dalam Meta Business Suite.",
    analyticsSocialAudienceTrends: "Trend audiens", analyticsSocialFollows: "Follows", analyticsSocialUnfollows: "Unfollows",
    analyticsSocialNetFollows: "Follows bersih", analyticsSocialMessagingContacts: "Kenalan mesej (baharu)",
    analyticsSocialFollowersLifetime: "Followers (seumur hidup)", analyticsSocialReturningViewers: "Penonton berulang",
    analyticsSocialEngagedFollowers: "Followers terlibat", analyticsSocialSuiteOnly: "Meta Business Suite sahaja",
    analyticsAdsManageTitle: "Urus iklan", analyticsAdsManageNote: "Iklan baharu bermula dijeda. Tiada perbelanjaan sehingga anda sahkan.", analyticsAdsCreate: "Cipta kempen (dijeda)", analyticsAdsName: "Nama kempen", analyticsAdsDailyBudget: "Bajet harian (RM)", analyticsAdsObjective: "Matlamat", analyticsAdsPause: "Jeda", analyticsAdsResume: "Sambung", analyticsAdsEdit: "Edit", analyticsAdsSave: "Simpan", analyticsAdsCancel: "Batal", analyticsAdsSample: "Sampel", analyticsAdsConfirmTitle: "Mula berbelanja?", analyticsAdsConfirmBody: "Ini akan mengaktifkan iklan dan Meta mungkin caj akaun iklan anda. Teruskan hanya jika anda luluskan bajet.", analyticsAdsConfirmYes: "Ya, aktifkan", analyticsAdsCampaigns: "Kempen", analyticsAdsAdsets: "Set iklan", analyticsAdsAds: "Iklan", analyticsAdsPaused: "Dijeda", analyticsAdsActive: "Aktif", analyticsAdsScheduled: "Dijadualkan", analyticsAdsRunning: "Berjalan", analyticsAdsEnded: "Tamat", analyticsAdsScheduleStart: "Mula", analyticsAdsScheduleEnd: "Tamat (jeda automatik)", analyticsAdsScheduleNote: "Jadual (waktu Malaysia). Meta hentikan penghantaran automatik pada waktu tamat.", analyticsAdsActivateOnSchedule: "Aktifkan ikut jadual (boleh berbelanja — pengesahan diperlukan)", analyticsSocialAdsTitle: "Keputusan iklan (30 hari lepas)", analyticsSocialAdSpend: "Perbelanjaan", analyticsSocialAdSuggestion: "Cadangan iklan seterusnya", analyticsSocialAdSuggestionBody: "Boost pos {format} ({views} views, format terbaik anda) dengan objektif {objective}.", analyticsSocialAdTopPost: "Pos teratas:", analyticsSocialAdSuggestionNote: "Cadangan sahaja — tiada iklan dicipta dan tiada wang dibelanjakan tanpa kelulusan anda.", analyticsSocialAudienceTrendsNote: "Sesetengah nombor audiens hanya tersedia dalam Meta Business Suite. Follows bersih = follows − unfollows.",
    analyticsGoogleOff: "Google belum disambung",
    analyticsGoogleWaiting: "Google disambung — data kata kunci akan muncul tidak lama lagi",
    analyticsSeoKeywords: "Kata kunci dijejak",
    usersTitle: "Konfigurasi pengguna",
    chatTimeout: "Tamat masa sembang (minit)",
    chatTimeoutHint: "Berapa lama kesunyian pelanggan menamatkan serahan kepada staf dan mengembalikan bot. Lalai ialah 5 minit.",
    loginKickout: "Tendang keluar log masuk (minit)",
    loginKickoutHint: "Berapa lama seseorang boleh diam sebelum log keluar. Lalai ialah 10 minit. Masa paling singkat ialah 5 minit.",
    usersCompany: "Syarikat",
    usersRole: "Peranan",
    usersPermission: "Kebenaran",
    usersCreate: "Pengguna",
    usersCode: "Kod",
    usersName: "Nama",
    usersLogin: "Login ID",
    usersEmail: "E-mel",
    usersPassword: "Kata laluan",
    usersSave: "Simpan",
    usersSaved: "Disimpan.",
    usersLocked: "Pemilik dan admin kekal dengan setiap halaman.",
    usersEmpty: "Tiada apa-apa lagi.",
    signedIn: "Sudah log masuk",
    accountTitle: "Butiran pengguna", accountProfile: "Profil", accountContactSection: "Hubungan", accountBack: "Kembali",
    accountName: "Nama",
    accountEmail: "E-mel",
    accountUsername: "Nama pengguna",
    accountCompany: "Syarikat",
    accountRole: "Peranan",
    accountContact: "Telefon / WhatsApp hubungan",
    accountContactSave: "Simpan hubungan",
    accountContactSaved: "Hubungan disimpan.",
    accountSecurity: "Keselamatan", accountChangePassword: "Tukar kata laluan", accountCurrentPassword: "Kata laluan semasa", accountNewPassword: "Kata laluan baharu (sekurang-kurangnya 8 aksara)", accountPasswordChanged: "Kata laluan ditukar.", account2fa: "Pengesahan dua faktor", account2faOff: "Belum tersedia", accountSessions: "Sesi", accountSessionCurrent: "Peranti ini", accountSignOutAll: "Log keluar semua sesi", accountNotifications: "Pilihan pemberitahuan", accountNotifyEmail: "Pemberitahuan e-mel", accountNotifyWhatsapp: "Pemberitahuan WhatsApp", accountBillingContact: "Hubungan bil", accountBillingName: "Nama hubungan bil", accountBillingEmail: "E-mel hubungan bil", accountBillingPhone: "Telefon hubungan bil", accountPreferences: "Pilihan", accountLanguage: "Bahasa", accountTimezone: "Zon masa", accountCurrency: "Mata wang", accountSaveSettings: "Simpan tetapan", accountSettingsSaved: "Tetapan disimpan.",
    editPhoto: "Sunting foto",
    editPhotoHint: "PNG, JPG, WEBP, atau GIF. 3MB atau lebih kecil.",
    editPhotoCompany: "Ini foto syarikat. Setiap orang dalam syarikat ini akan melihatnya.",
    usersColony: "Koloni",
    usersIndustry: "Industri",
    usersIndustryChoose: "Pilih industri",
    colonySprout: "Sprout",
    colonySproutFor: "Untuk pengasas solo dan satu cawangan",
    colonySprout1: "1 chatbot AI",
    colonySprout2: "3 saluran yang disambung",
    colonySprout3: "Kalendar kandungan bulanan",
    colonySprout4: "Peti masuk petunjuk dan CRM asas",
    colonyGrove: "Grove",
    colonyGroveFor: "Untuk jenama yang berkembang dengan pasukan kecil",
    colonyGroveTag: "Paling dipilih",
    colonyGrove1: "5 chatbot AI dengan personaliti berbeza",
    colonyGrove2: "10 saluran yang disambung",
    colonyGrove3: "Pembina corong dan automasi susulan",
    colonyGrove4: "Laporan prestasi mingguan",
    colonyCanopy: "Agency",
    colonyCanopyFor: "Untuk agensi dan kumpulan berbilang cawangan",
    colonyCanopy1: "999 chatbot dan 50 saluran",
    colonyCanopy2: "Bot suara dan pasar pakar manusia",
    colonyCanopy3: "Laporan pelanggan white-label",
    colonyCanopy4: "Onboarding keutamaan",
    billingTitle: "Bil",
    billingSubtitle: "Kini {colony} — {status}. {mode} Pelan baharu dibil dalam RM.",
    billingModePlatform: "Mod: token platform (kami meter dan bil).",
    billingModeByok: "Mod: token byok (kunci anda).",
    planFree: "Percuma",
    planFreeFor: "Permulaan — cuba platform",
    planFree1: "1 chatbot",
    planFree2: "20 item pengetahuan",
    planFree3: "1 saluran",
    planFree4: "50,000 token / bln",
    planFree5: "Token platform sahaja",
    planSprout: "Sprout",
    planSproutFor: "Klinik atau kedai solo",
    planSprout1: "1 chatbot",
    planSprout2: "200 item pengetahuan",
    planSprout3: "3 saluran",
    planSprout4: "500,000 token / bln",
    planSprout5: "BYOK dibenarkan",
    planGrove: "Grove",
    planGroveFor: "PKS berbilang cawangan",
    planGrove1: "5 chatbot",
    planGrove2: "2,000 item pengetahuan",
    planGrove3: "10 saluran",
    planGrove4: "5,000,000 token / bln",
    planGrove5: "BYOK dibenarkan",
    planCanopy: "Agency",
    planCanopyFor: "Agensi / perusahaan",
    planCanopy1: "999 chatbot",
    planCanopy2: "50,000 item pengetahuan",
    planCanopy3: "50 saluran",
    planCanopy4: "50,000,000 token / bln",
    planCanopy5: "BYOK dibenarkan",
    planDefault: "Lalai",
    planCurrent: "Semasa",
    planSwitch: "Tukar pelan",
    billingSwitchTitle: "Tukar pelan?",
    billingCurrentPlan: "Pelan semasa",
    billingNewPlan: "Pelan baharu",
    billingDowngradeNote: "Anda masih mempunyai langganan {current} sehingga {date}. Mahu turun taraf ke {target} mulai kitaran seterusnya? {current} kekal sehingga tarikh itu.",
    billingUpgradeNote: "Naik taraf ke {target} pada {price} berkuat kuasa serta-merta selepas checkout.",
    billingConfirmDowngrade: "Turun taraf kitaran seterusnya",
    billingConfirmUpgrade: "Naik taraf sekarang",
    billingCancel: "Batal",
    billingPendingDowngrade: "Tukar ke {target} ({interval}) dijadualkan pada {date}. {current} kekal aktif sehingga itu. Tiada caj sekarang.",
    billingCancelPending: "Batalkan turun taraf tertunda",
    billingStop: "Batalkan langganan",
    billingStopTitle: "Batalkan langganan?",
    billingStopNote: "Anda kekal mempunyai akses sehingga {date} (akhir tempoh semasa), kemudian langganan berhenti. Anda boleh sambung semula bila-bila masa sebelum itu.",
    billingStopImmediate: "Batalkan serta-merta (akses berhenti sekarang)",
    billingStopConfirm: "Batal pada akhir tempoh",
    billingStopConfirmNow: "Batal sekarang",
    billingCancellingBanner: "Langganan berhenti pada {date}. Akses kekal sehingga itu.",
    billingResume: "Sambung semula langganan",
    billingHistory: "Sejarah langganan",
    billingHistoryEmpty: "Tiada pembayaran berjaya lagi.",
    billingManage: "Urus langganan",
    billingManageLine: "Kemas kini kad, muat turun invois, atau batal.",
    billingPortal: "Buka portal bil Stripe",
    billingMonthly: "Bulanan",
    billingYearly: "Tahunan",
    billingIntervalLabel: "Tempoh bil",
    billingYearlySave: "Tahunan jimat {pct}%",
    billingMonthlyNote: "Dibil setiap bulan dalam RM.",
    billingYearlyNote: "Harga sebulan dipaparkan; dibil sekali setahun dalam RM.",
    billingPerMonth: "bln",
    billingPerYear: "thn",
    billingBilledMonthly: "Dibil bulanan",
    billingBilledYearly: "Dibil tahunan: {total}/thn",
    billingCustom: "Custom",
    billingContactSales: "Hubungi jualan",
    billingAgencyNote: "Harga custom — hubungi kami",
    billingMoveToRm: "Tukar ke harga RM",
    billingSwitchInterval: "Tukar tempoh",
    billingGrandfathered: "Anda dalam pelan USD grandfathered ({price}/bln). Harga itu kekal sehingga {date} — kami tidak akan caj harga RM baharu secara mengejut. Tukar ke RM dijadualkan pada akhir kitaran, dan anda lengkapkan checkout ketika itu.",
    billingGrandfatheredShort: "Harga semasa anda: {price}/bln (grandfathered)",
    billingMyrNotConfigured: "Harga MYR Stripe belum disediakan. Sync harga Stripe untuk cipta harga RM Sprout/Grove dalam Stripe secara automatik — checkout kemudian caj dalam RM sebenar.",
    billingStripeSecretMissing: "Stripe belum disediakan: server tiada STRIPE_SECRET_KEY. Tetapkan dalam .env server dan restart, kemudian Sync harga Stripe. Tiada kad boleh dicaj sehingga itu.",
    billingStripeMock: "Mod pembayaran mock aktif (APP_MOCK_PAYMENT). Tukar pelan aktif tanpa caj kad.",
    billingStripeSync: "Sync harga Stripe",
    billingStripeSynced: "Harga MYR Stripe sedia. Checkout RM kini live.",
    billingStripeSyncFailed: "Sync harga Stripe gagal. Semak kunci Stripe server, kemudian cuba lagi.",
    billingPendingCheckoutDue: "Tukaran anda ke {target} ({interval}) sudah sampai masanya. Lengkapkan checkout RM untuk teruskan {target}; {current} kekal sehingga anda buat.",
    billingCompleteCheckout: "Lengkapkan checkout RM",
    billingCompleteCheckoutNote: "Lengkapkan checkout sekarang untuk mula {target} pada {price}. Ini caj RM pertama — tiada caj sebelum ini.",
    billingPendingSwitchNote: "Tiada caj sekarang. Anda kekal {current} sehingga {date}. {target} pada {price} bermula kitaran seterusnya; jika checkout diperlukan, anda lengkapkannya ketika itu. Anda boleh batalkan tukaran tertunda ini bila-bila masa sebelum itu.",
    billingConfirmPendingSwitch: "Jadualkan tukaran",
    chatHi: "Hai, {name}.",
    chatHiPlain: "Hai.",
    chatIsolated: "Setiap chatbot diasingkan sepenuhnya — pengetahuan, sejarah sembang, dan cache milik klinik itu sahaja. Lebih anda susun, lebih bijak setiap satu.",
    chatThisMonth: "Bulan ini",
    chatTokensUsed: "token digunakan",
    chatQuotaLine: "{pct}% daripada kuota pelan {colony}",
    chatCacheRate: "Kadar padanan cache",
    chatServed: "{n} jawapan tanpa LLM",
    chatbotCount: "Chatbot",
    chatYours: "Chatbot anda",
    chatCreate: "+ Cipta chatbot baharu",
    chatLive: "LIVE",
    chatDraft: "DRAFT",
    chatChannelCount: "{n} saluran",
    chatChannelShared: "Nombor syarikat dikongsi",
    chatUnanswered: "{n} belum dijawab",
    chatKnowledge: "pengetahuan",
    chatCache30: "padanan cache 30h",
    chatMessages30: "mesej 30h",
    chatBasics: "Asas",
    chatBotName: "Nama bot (ditunjukkan kepada pelanggan)",
    chatNamePh: "cth. Luna from Glow Clinic",
    chatIndustry: "Industri",
    chatIndustryPh: "cth. klinik estetik",
    chatLanguage: "Bahasa utama",
    chatProvider: "Pembekal LLM",
    chatGreeting: "Mesej alu-aluan",
    chatGreetingPh: "Biarkan kosong untuk lalai",
    chatPersonality: "Personaliti",
    chatVibe: "Pilih suasana. Boleh ditukar bila-bila masa.",
    chatContext: "Konteks perniagaan tambahan (pilihan)",
    chatContextPh: "cth. Kami hanya tempah janji temu Isnin–Sabtu 10am–7pm.",
    chatCreateTitle: "Cipta sebuah chatbot",
    chatCreateLead: "Beri bot nama dan suara. Ia ada cache soal-jawab sendiri, diasingkan daripada klinik lain.",
    chatCancel: "Batal",
    chatCreateBot: "Cipta chatbot",
    langEnglish: "English",
    langMalay: "Bahasa Malaysia",
    langMandarin: "Mandarin",
    langCantonese: "Cantonese",
    botGentle: "Gentle & Empathetic",
    botGentleDetail: "Lembut, sabar, suara perlahan. Paling sesuai untuk penjagaan kesihatan, kesejahteraan, kaunseling.",
    botProfessional: "Professional & Direct",
    botProfessionalDetail: "Jelas, ringkas, seperti perniagaan. Paling sesuai untuk B2B, undang-undang, kewangan, perundingan.",
    botPlayful: "Playful & Friendly",
    botPlayfulDetail: "Ramah, riang, guna emoji. Paling sesuai untuk makanan, gaya hidup, fesyen, jenama belia.",
    botConfident: "Confident & Cocky",
    botConfidentDetail: "Berani, tegas, penuh keyakinan. Paling sesuai untuk mewah, prestasi, gaya hidup premium.",
    botCalm: "Calm & Trustworthy",
    botCalmDetail: "Tenang, meyakinkan, sabar. Paling sesuai untuk insurans, perubatan, perkhidmatan kewangan.",
    botChatty: "Chatty & Warm",
    botChattyDetail: "Mesra tetamu, mengingati pelanggan. Paling sesuai untuk hotel, restoran, estetik.",
    botExpert: "Expert & Technical",
    botExpertDetail: "Pengetahuan produk yang dalam, tepat, tanpa berlebih. Paling sesuai untuk kejuruteraan, automotif, peralatan khusus.",
    botBrief: "Pendek & ringkas",
    botBriefDetail: "Sedikit perkataan. Satu jawapan yang jelas. Tiada sembang tambahan.",
    botPleasing: "Suka menyenangkan",
    botPleasingDetail: "Mesra dan mudah setuju. Lembutkan penolakan, dan cari ya yang pelanggan boleh terima.",
    botSalesfriendly: "Jurujual · Mesra",
    botSalesfriendlyDetail: "Manfaat, satu soalan kelayakan, jawab bantahan dengan jujur, langkah booking/deposit yang jelas.",
    botSalesconsultant: "Jurujual · Perunding",
    botSalesconsultantDetail: "Fahami keperluan dan kekangan dahulu, banding pilihan sesuai, kemudian cadangkan.",
    botSalescloser: "Jurujual · Closer",
    botSalescloserDetail: "Tutup jualan dengan yakin melalui pilihan booking/deposit khusus. Tiada urgensi palsu atau tekanan.",
    botFriendly: "Mesra",
    botFriendlyDetail: "Hangat dan semula jadi, tanpa hard sell, tetap bimbing ke langkah seterusnya.",
    botMalaysia: "Gaya Malaysia",
    botMalaysiaDetail: "Campuran EN/BM/Manglish semula jadi, lah/ya secara berpada, bukan karikatur.",
    chatTonePreview: "Pratonton / uji nada",
    chatTonePreviewNote: "Contoh sahaja — tidak dihantar kepada pelanggan. Menggunakan mod yang dipilih di atas, walaupun belum disimpan.",
    chatToneSamplePlaceholder: "Taip contoh mesej pelanggan",
    chatTonePreviewButton: "Pratonton balasan",
    chatCharacter: "Watak",
    chatCharacterLead: "Pilih mana-mana gabungan. Pelanggan mendengar suara ini.",
    chatCharacterSave: "Simpan watak",
    chatCharacterSaved: "Watak disimpan. Balasan baru menggunakannya.",
    chatCharacterNone: "Cipta chatbot sebelum memilih watak.",
    chatCharacterBot: "Chatbot",
    soon: "Soon",
    digestTitle: "Ringkasan pembelajaran bot",
    digestSummary: "{n} menunggu semakan: {u} tidak dijawab, {c} pembetulan.",
    digestOldest: "Paling lama menunggu {d} hari.",
    digestAllClear: "Semua selesai — tiada pembetulan atau soalan tidak dijawab menunggu.",
    digestReview: "Semak",
    digestDismiss: "Tutup untuk hari ini",
    digestReviewTitle: "Semak pembelajaran bot",
    digestReviewLead: "Luluskan untuk tambah ke pengetahuan bot. Tiada apa dipelajari sehingga anda luluskan.",
    digestUnanswered: "Tidak dijawab",
    digestCorrection: "Pembetulan",
    digestBotSaid: "Bot kata:",
    digestAnswerPlaceholder: "Tulis jawapan yang betul…",
    digestApprove: "Luluskan",
    digestReject: "Tolak",
    evalTitle: "Penilaian bot",
    evalLead: "Semak retrieval (Recall@k, nDCG) dan groundedness (nombor jawapan vs bukti) dengan kes golden. Setiap kes draf satu jawapan, jadi run guna token model.",
    evalRun: "Jalankan penilaian",
    evalRunning: "Berjalan",
    evalCases: "Kes",
    evalAllCases: "Semua",
    evalPass: "Lulus",
    evalFail: "Gagal",
    evalGatePass: "Gate lulus",
    evalGateFail: "Gate tidak lulus",
    evalSummary: "{passed}/{total} kes lulus · {scored} dinilai retrieval",
    evalNotScored: "tidak dinilai",
    evalCitation: "Ketepatan sitasi",
    evalGrounded: "Kadar grounded",
    evalAccuracy: "Ketepatan",
    evalHandover: "Kadar handover",
    evalJudge: "Judge LLM",
    evalHistoryNotSaved: "Run siap tetapi sejarah tidak dapat disimpan.",
    evalAnswer: "Jawapan",
    evalExpected: "Bukti dijangka",
    evalRetrieved: "Retrieved (terbaik dulu)",
    evalNoRetrieved: "Tiada apa retrieved.",
    evalUnsupported: "Nombor tidak disokong",
    evalUngrounded: "nombor tidak disokong",
    evalHistory: "Run lepas",
    evalNoHistory: "Belum ada run penilaian.",
    traceWhy: "Kenapa jawapan ini",
    traceTitle: "Kenapa jawapan ini",
    traceStaffOnly: "Staf sahaja — pelanggan tidak nampak ini.",
    traceNone: "Tiada trace retrieval direkod untuk mesej ini.",
    traceModel: "Model / route",
    traceOutcome: "Hasil",
    traceConfidence: "Keyakinan",
    traceKnowledgeVersion: "Versi pengetahuan",
    traceBudget: "Bajet konteks",
    traceEvidence: "Bukti digunakan ({n})",
    traceCache: "Dijawab dari cache FAQ — tiada retrieval pengetahuan untuk mesej ini.",
    traceGreeting: "Balasan salam — tiada retrieval pengetahuan untuk mesej ini.",
    traceNoPassages: "Tiada petikan bukti masuk prompt untuk balasan ini.",
    traceEffective: "berkuat kuasa",
    traceKeywordHit: "padanan kata kunci",
    traceNeighbor: "chunk jiran",
    traceScores: "vektor {cos} · kata kunci {kw} · fused {score} · rerank {rerank}",
    traceMemoryUsed: "Memori terpilih digunakan ({n})",
    traceMemoryBadge: "Memori terpilih",
    traceMemoryWins: "fakta disahkan, dipercayai dahulu mengatasi dokumen pengetahuan",
    memoryTab: "Memori",
    memoryTabKnowledge: "Pengetahuan",
    memoryTitle: "Memori terpilih",
    memoryExplain: "Memori = fakta disahkan yang dipercayai bot dahulu.",
    memoryKnowledgeExplain: "Pengetahuan = dokumen yang dicari bot.",
    memorySeedNote: "Cadangan auto-draf: {n} menunggu. Tiada apa dipercayai sehingga anda meluluskan.",
    memoryManualShow: "Tambah manual (pilihan)",
    memoryManualHide: "Sembunyi tambah manual",
    memorySourceSetup: "Daripada persediaan perniagaan",
    memorySourceCustomerChat: "Daripada sembang pelanggan",
    memorySourceBooking: "Daripada tempahan",
    memorySourceLead: "Daripada butiran pelanggan",
    custMemoryProposals: "Cadangan auto-draf ({n})",
    custMemoryProposalRejected: "Cadangan ditolak.",
    memoryLead: "Pengetahuan = dokumen yang dicari bot. Memori = fakta disahkan yang dipercayai bot dahulu. Cadangan didraf automatik daripada persediaan, pengetahuan, pembetulan dan sembang anda — hanya lulus, sunting atau tolak. Anda tidak perlu menulis memori dari kosong.",
    memoryShowHistory: "Tunjuk yang diganti / dipadam",
    memoryCategory: "Kategori",
    memoryCatPolicies: "Polisi",
    memoryCatPricing: "Nota harga",
    memoryCatServices: "Perkhidmatan",
    memoryCatTone: "Nada / Keutamaan",
    memoryCatOperations: "Operasi",
    memoryCatGeneral: "Umum",
    memoryTitlePlaceholder: "Tajuk fakta, cth. Waktu operasi",
    memoryContentPlaceholder: "Fakta semasa, cth. Buka setiap hari 10am-7pm. Kemasukan terakhir 6:30pm.",
    memoryEffective: "Berkuat kuasa",
    memoryUpdated: "Dikemas kini",
    memoryAdd: "Tambah memori",
    memorySaving: "Menyimpan",
    memorySaved: "Memori disimpan. Balasan baharu menggunakannya dahulu.",
    memoryNoSensitive: "Jangan simpan nombor IC, butiran kad, kata laluan atau butiran perubatan pelanggan di sini.",
    memoryEmpty: "Belum ada memori disahkan. Luluskan cadangan auto-draf di atas dan bot akan mempercayai fakta itu dahulu, mengatasi dokumen pengetahuan.",
    memorySuperseded: "Diganti — bot guna versi baharu",
    memoryDeleted: "Dipadam",
    memoryRetire: "Tamatkan (ganti)",
    memoryRetired: "Ditamatkan. Bot tidak lagi menggunakan versi ini.",
    memoryDeleteConfirm: "Padam memori ini? Bot akan berhenti menggunakannya. Sejarah disimpan untuk audit.",
    memoryDeletedNote: "Memori dipadam.",
    memoryHistory: "Sejarah versi",
    memoryEdit: "Sunting memori",
    memoryEditLead: "Menyimpan mencipta versi baharu dan menggantikan yang lama. Versi lama kekal dalam sejarah dan tidak lagi digunakan.",
    memorySaveNewVersion: "Simpan sebagai versi baharu",
    memorySourceManual: "Manual",
    memorySourceCorrection: "Pembetulan",
    memorySourceKnowledge: "Pengetahuan",
    memorySourceUnanswered: "Belum dijawab",
    memoryProposals: "Cadangan memori",
    memoryProposalsLead: "Didraf automatik daripada persediaan perniagaan, dokumen pengetahuan, pembetulan staf dan soalan belum dijawab. Lulus, sunting atau tolak — tiada apa dipercayai sehingga anda meluluskan.",
    memoryProposalsEmpty: "Tiada cadangan menunggu.",
    memoryProposalPlaceholder: "Tulis fakta yang betul untuk diingati…",
    memoryApprove: "Lulus sebagai memori",
    memorySensitiveWarn: "Mengandungi butiran sensitif — buang sebelum menyimpan.",
    digestMemoryProposals: "{n} cadangan memori menunggu — luluskan sebagai memori terpilih dalam Semak atau Latih bot > Memori. {m} memori aktif.",
    custMemoryTitle: "Memori pelanggan",
    custMemoryLead: "Didraf automatik daripada sembang, tempahan dan butiran pelanggan ini — lulus, sunting atau tolak. Pelanggan tidak pernah menulis ini. Dikongsi merentas saluran dipautkan untuk perniagaan ini sahaja; tiada IC, pembayaran atau butiran perubatan.",
    custMemoryEmpty: "Belum ada yang diingati. Tambah keutamaan di bawah atau biar bot belajar daripada sembang.",
    custMemoryShared: "Dikongsi merentas saluran dipautkan",
    custMemoryChats: "{n} sembang sebelum ini",
    custMemoryLastBooking: "Tempahan terakhir",
    custMemoryFacts: "Keutamaan (satu Kunci=nilai setiap baris)",
    custMemoryLanguage: "Bahasa pilihan",
    custMemoryStaffNote: "Nota pembetulan staf",
    custMemoryStaffNotePlaceholder: "cth. Lebih suka Ahad, bukan Sabtu",
    custMemoryBookingHistory: "Ringkasan sejarah tempahan",
    custMemorySave: "Simpan memori",
    custMemorySaved: "Memori pelanggan disimpan.",
    custMemoryOptOut: "Keluar daripada memori",
    custMemoryOptOutConfirm: "Matikan memori untuk pelanggan ini? Keutamaan dan sejarah tempahan yang diingati akan dikosongkan.",
    custMemoryOptedOut: "Memori dimatikan untuk pelanggan ini. Bot tidak mengingati keutamaan atau sejarah tempahan.",
    custMemoryOptedOutNote: "Memori dimatikan dan dikosongkan.",
    custMemoryOptIn: "Hidupkan semula memori",
    custMemoryOptedIn: "Memori dihidupkan semula.",
    custMemoryDelete: "Padam memori",
    custMemoryDeleteConfirm: "Padam memori pelanggan ini untuk perniagaan ini? Perbualan dan tempahan kekal.",
    custMemoryDeleted: "Memori pelanggan dipadam.",
    usersFilter: "Tapis",
    usersEdit: "Sunting",
    usersDelete: "Padam",
    usersCancel: "Batal",
    usersActions: "Tindakan",
    usersNew: "+ New",
    usersCreateAction: "Cipta",
    usersDeleteSelected: "Padam dipilih",
    confirmDeleteTitle: "Padam?",
    confirmDeactivateTitle: "Nyahaktif?",
    confirmDeleteOne: "Ini akan memadam baris ini.",
    confirmDeleteMany: "Ini akan memadam {n} baris.",
    confirmDeletePassword: "Kata laluan anda",
    confirmDeletePasswordHint: "Taip kata laluan anda untuk memadam",
    confirmDeactivateOne: "Ini akan menyahaktifkan baris ini.",
    confirmDeactivateMany: "Ini akan menyahaktifkan {n} baris.",
    confirmDeactivateCompanyOne: "Ini akan menyahaktifkan syarikat ini dan setiap pengguna di dalamnya.",
    confirmDeactivateCompanyMany: "Ini akan menyahaktifkan {n} syarikat dan setiap pengguna di dalam syarikat itu.",
    usersActivate: "Aktifkan",
    usersStatus: "Status",
    roleOwner: "Pemilik",
    roleStaff: "Kakitangan",
    roleAdmin: "Admin",
    roleSuperuser: "Superuser",
    usersKeepOwner: "Syarikat mesti menyimpan sekurang-kurangnya seorang pemilik.",
    superuserPermissionKept: "Kebenaran superuser Antcore tidak boleh dipadam.",
    superuserPermissionKeptNote: "Kebenaran superuser Antcore dikekalkan."
  },
  zh: {
    login: "登录",
    email: "用户名",
    password: "密码",
    enter: "登录",
    hint: "请使用为贵公司保存的邮箱和密码，或使用该邮箱的 Google 账号继续。",
    idleSignedOut: "由于一段时间未使用，您已退出登录。",
    sample: "示例：billing@demo-clinic.local / demo-clinic",
    dashboard: "仪表板",
    mobile: "手机版",
    onboarding: "设置向导",
    setupBannerTitle: "完成您的业务设置",
    setupBannerBody: "15 分钟清单：连接渠道、导入价格、设置预约时间、测试私信、上线。",
    setupCompleteTitle: "设置完成——您已上线 🎉",
    setupCompleteBody: "您的设置已 100% 完成，设置向导已从侧边栏隐藏。随时可在设置与账单重新打开。",
    setupReopen: "重新打开设置向导",
    setupReopenHint: "随时重新运行 6 步设置向导——检查渠道、知识库、日历和上线健康状态。",
    setupDismiss: "关闭",
    setupNextStep: "下一步：第",
    setupResume: "继续设置",
    setupScore: "设置分数",
    engine: "AI 引擎中心",
    funnel: "漏斗搭建",
    social: "社交发布",
    child: "Chatbot",
    crm: "CRM 与集成",
    intake: "WhatsApp 问题",
    knowledge: "知识库",
    market: "人才市场",
    expertApprovals: "专家批准",
    analytics: "分析与报表",
    payments: "付款",
    wallet: "钱包",
    waba: "WhatsApp 设置",
    widget: "网站 Widget",
    paymentHistory: "付款记录",
    paymentHistoryEmpty: "此客户尚无付款记录。",
    paymentTotalPaid: "已付总额（净额）",
    support: "支持与 SLA",
    integrations: "集成",
    billing: "设置与账单",
    users: "用户配置",
    routing: "模型路由",
    routingHint: "打开行业可编辑照片、中文、技术与一般问题的模型顺序（默认与学习）。",
    routingSaved: "顺序已保存。",
    routingSaveFailed: "顺序未能保存。",
    models: "LLM 模型",
    modelsTitle: "LLM 模型",
    modelsHint: "为每个平台 LLM 选择对话模型。选环境默认可保留服务器设置。",
    modelsProvider: "提供商",
    modelsDbModel: "数据库模型",
    modelsPrice: "价格",
    modelsPerMillion: "/百万",
    modelsPriceUnknown: "见提供商",
    modelsEnvPrice: "环境",
    modelsUseEnv: "环境默认",
    modelsPriceNote: "标价为每百万 token 美元（输入 / 输出），截至",
    modelsSavePriceHint: "保存前价格",
    modelsNoChanges: "没有要保存的更改。",
    modelsEnv: "环境默认",
    modelsEffective: "实际使用",
    modelsSource: "来源",
    modelsSourceDb: "数据库",
    modelsSourceEnv: "环境",
    modelsBlankEnv: "环境默认",
    modelsSave: "保存模型",
    modelsSaved: "模型 id 已保存。",
    modelsSaveFailed: "无法保存模型 id。",
    routingIndustry: "行业",
    routingPhoto: "照片",
    routingChinese: "中文",
    routingTechnical: "技术问题",
    routingGeneral: "一般问题",
    routingStatus: "状态",
    routingLastRearranged: "上次重排",
    routingLearning: "学习中",
    routingDefault: "默认",
    routingBack: "行业列表",
    routingDefaultOrder: "你的默认顺序",
    routingLearnedOrder: "当前学习顺序",
    routingBotUsesNow: "机器人正在使用",
    routingDefaultHint: "展开后拖动模型，然后点击本卡片的 Save。",
    routingUnsaved: "有未保存更改 — 请点击本卡片的 Save。",
    routingLearningIdle: "每个模型有足够评分后才开始学习。",
    routingLearningOn: "学习已开启 — 模型评分足够时机器人使用学习顺序。",
    routingLearningOff: "仍在使用默认顺序。员工评分足够后才开始学习。",
    routingOpenIndustry: "打开行业以编辑照片、中文与问题顺序。",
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
    account: "账户",
    close: "关闭",
    collapse: "收起侧边栏",
    expand: "展开侧边栏",
    when: "排期时间",
    media: "媒体链接",
    igMedia: "Instagram 需要媒体链接。",
    posts: "帖子",
    postDetail: "帖子详情",
    postedAt: "发布时间",
    externalPostId: "外部帖子 ID",
    whatsappCta: "WhatsApp 链接",
    createdAt: "创建时间",
    autoPost: "自动发布",
    autoPostOff: "自动发布尚未上线。",
    autoPostReady: "开启后，antcore 会在选定的工作日（Asia/Kuala_Lumpur）用 AI 排程一条 Facebook 帖子。使用 Facebook Connect 后的主页令牌。",
    turnOnAutoPost: "开启自动发布",
    turnOffAutoPost: "关闭自动发布",
    autoPostHourLabel: "大约发布时间",
    editAutoPostSettings: "编辑设置",
    autoPostContentLabel: "描述帖子内容",
    autoPostContentHint: "例如：推广午餐套餐和新菜单，语气亲切，用中文和英文，提到 WhatsApp 预订。",
    autoPostContentRequired: "请先描述内容，AI 才知道要发什么。",
    autoPostTimeLabel: "发布时间",
    autoPostTimeRequired: "请设置发布时间。",
    autoPostDaysLabel: "星期",
    autoPostDaysRequired: "请至少选择一天。",
    autoPostConnectFirst: "请先连接 Facebook 主页，再开启自动发布。",
    selected: "已选",
    cancel: "取消",
    posted: "已发布",
    autoReply: "AI 自动回复",
    autoReplyOff: "自动回复未连接。",
    autoReplyReady: "拉取主页评论并用公司 AI 回复。Facebook 已连接时每 30 秒自动同步评论。使用 Facebook Connect 后的主页令牌。",
    oneReply: "通过 AI 助手起草一条回复",
    syncComments: "同步评论",
    refreshFeed: "刷新帖子与评论",
    allMessages: "所有消息",
    enableInstagramFromFacebook: "从 Facebook 主页启用 Instagram",
    enableInstagramFromFacebookHint: "使用已关联到已连接 Facebook 主页的 Instagram 账号——无需 Instagram 登录或双重验证。",
    instagramEnabledFromFacebook: "已从 Facebook 主页启用 Instagram",
    instagramSyncStarted: "Instagram 帖子、评论和私信正在同步。",
    facebookComments: "Facebook 评论",
    instagramComments: "Instagram 评论",
    connectInstagramPrompt: "Instagram 未连接。请以主页管理员身份（Nuvo Clinic 为 Darryl）从 Dashboard / Funnel Builder 连接 Instagram——连接后 DM 与评论自动同步。",
    replyInSocial: "在 Social Publisher → 主页评论中回复。",
    pendingReply: "待回复",
    facebookUser: "Facebook 用户",
    instagramUser: "Instagram 用户",
    attachmentOnlyComment: "[附件]",
    repliedSkipped: "已回复 / 已跳过",
    commentReplyPlaceholder: "写回复…",
    sendReply: "发送回复",
    realFeedNote: "真实 Facebook 主页帖子 + Instagram 内容（连接后）。待回复评论置顶，如 Business Suite。",
    igConnectForComments: "连接 Instagram 后可在此获取其帖子与评论。",
    syncFacebookLeads: "同步 Facebook 线索",
    facebookLeads: "Facebook 线索",
    facebookLeadsSynced: "Facebook 线索已同步",
    facebookLeadsSyncBackground: "同步在后台继续 — 稍后刷新查看。",
    facebookLeadsSyncStopWaiting: "停止等待",
    facebookLeadAdsGated: "线索广告尚未完全连接。请重新连接 Facebook 并允许 Meta 要求的所有项目，然后再次同步。",
    leadSourceAll: "全部",
    leadSourceFacebook: "Facebook",
    leadSourceWhatsapp: "WhatsApp",
    leadSourceInstagram: "Instagram",
    syncInstagramLeads: "同步 Instagram 线索",
    instagramLeads: "Instagram 线索",
    instagramLeadsSynced: "Instagram 线索已同步",
    instagramDmNotSharedYet: "Instagram 已连接，但 Meta 尚未分享客户私信内容。通常需要 Meta App Review 批准。帖子/评论仍可同步。",
    instagramDmPartiallyShared: "Instagram 已连接，但 Meta 可能尚未分享全部客户私信内容。通常需要 Meta App Review 批准。帖子/评论仍可同步。",
    instagramDmPermissionMissingPlain: "Instagram 已连接，但重新连接时未授予私信访问权限。请在 Dashboard 重新连接 Facebook，并允许 Instagram 私信访问。帖子/评论仍可同步。",
    instagramSyncRunningPlain: "Instagram 已连接，私信正在同步。",
    instagramLastSyncPlain: "上次同步：{time}",
    lastSyncedAtPlain: "上次同步 {time}",
    lastMessageAtPlain: "最后消息 {time}",
    lastSyncUnknown: "尚未记录上次同步",
    syncingPlain: "同步中…",
    syncFailedPlain: "上次同步失败 — 请再同步一次。",
    syncPartialPlain: "上次同步只完成了一部分 — 请再同步一次。",
    syncFailedReconnectPlain: "上次同步失败 — 请重新连接此账号，然后再检查。",
    retrySync: "重试同步",
    syncNow: "立即同步",
    syncRetryDonePlain: "同步完成 — 上方状态已更新。",
    syncRetryFailedPlain: "同步再次失败 — 请重新连接此账号，然后重试。",
    instagramSyncStorageFailedPlain: "Instagram 同步时我们这边出现存储错误，部分消息可能未导入。请再同步一次；如仍失败，请联系支持。",
    instagramMetaSharedCounts: "Meta 分享了 {fetched} 个会话；已导入 {imported} 个会话 / {messages} 条消息。",
    technicalDetails: "技术详情",
    instagramMessageAccess: "私信访问权限",
    instagramAccessGranted: "已授予",
    instagramAccessNotGranted: "未授予",
    instagramAccessUnknown: "未知",
    noChannelSessions: "暂无 {channel} 会话。",
    noFacebookLeads: "暂无 Facebook 线索。在 Dashboard 点击同步 Facebook 线索。",
    turnOnAutoReply: "开启自动回复",
    turnOffAutoReply: "关闭自动回复",
    pageComments: "主页评论",
    commentsEmpty: "尚未同步评论。",
    commentsSynced: "评论已同步。",
    aiReply: "AI 回复",
    latestActions: "最近 10 条",
    latestEmpty: "还没有帖子或 AI 回复。",
    openReply: "回复",
    postAction: "帖子",
    replyLabel: "回复",
    draftComment: "起草回复",
    live: "已开启",
    off: "关闭",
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
    generateAi: "用 AI 生成",
    strategyBasedOn: "基于你的真实数据：",
    strategySource_seo: "SEO",
    strategySource_geo: "GEO",
    strategySource_gbp: "GBP",
    strategySource_funnel: "漏斗",
    strategySource_chat: "聊天洞察",
    strategyHint_seo_not_connected: "在 Dashboard → Google 连接 Google Search Console 即可纳入搜索数据。",
    strategyHint_seo_no_data: "Search Console 已连接 — 在 Analytics → SEO 点 Refresh 同步。",
    strategyHint_geo_no_data: "在 Analytics → GEO 运行检查即可纳入 AI 可见度。",
    strategyHint_gbp_approval_pending: "Google Business Profile 审批中 — 批准后点 Refresh，数据自动纳入。",
    strategyHint_gbp_not_connected: "在 Dashboard → Google 连接 Google Business Profile。",
    strategyHint_gbp_no_data: "Business Profile 已连接 — 在 Analytics → GBP 点 Refresh。",
    strategyHint_funnel_no_data: "尚未记录 leads/预约。",
    strategyHint_chat_no_data: "尚无未回答问题数据。",
    strategyHint_error: "暂时无法读取此数据。",
    saveStaffNote: "保存员工备注",
    promptOptional: "给 AI 的可选方向（例如：主打附近客户的短视频）",
    aiGenerated: "AI 生成",
    generatedOn: "生成于",
    dateBackfilled: "日期为补录",
    staffNote: "员工备注",
    edit: "编辑",
    delete: "删除",
    deleteStrategyAsk: "删除这个策略？",
    noStageDataYet: "此阶段暂无数据。",
    insightsOk: "Insights",
    refreshInsights: "刷新 insights",
    scopeGranted: "已授权",
    scopeNotGranted: "未授权",
    scopeUnknown: "尚未检查 — 点刷新 insights",
    insightsUnavailable: "Insights 不可用",
    last28Days: "最近 28 天",
    last30Days: "最近 30 天",
    funnelEvent_AWARE: "看到我们的优惠",
    funnelEvent_ENGAGE: "开始聊天",
    funnelEvent_INTEREST: "询问疗程",
    funnelEvent_BOOKING: "请求预约",
    funnelEvent_CONVERTED: "成为客户",
    funnelEvent_CONVERTED_CUSTOMERS: "已转化客户",
    funnelEvent_STAMP_HOLDERS: "集章卡持有者",
    funnelEvent_REFERRAL_LEADS: "转介绍来源线索",
    funnelPopHint: "查看名单",
    funnelPopSearch: "搜索名字、渠道或主题",
    funnelPopEmpty: "这里还没有记录到人。",
    funnelPopTotal: "人/事件",
    funnelPopPrev: "上一页",
    funnelPopNext: "下一页",
    funnelAnonymous: "匿名访客",
    funnelOpenChat: "打开聊天",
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
    groupMarketing: "营销",
    connect: "连接",
    connected: "已连接",
    disconnect: "断开",
    disconnectAsk: "断开这个账户？",
    metaGuideTitle: "连接",
    metaGuideProfile: "Meta 通过管理您的主页和业务组合的个人 Facebook 账户连接——不是主页账户本身。",
    metaGuideSwitch: "如果 Facebook 要求切换账户，请切换到该个人管理员账户，然后在接下来的 Meta 页面选择您的业务组合和主页。这是正确路线；切换后才选择主页。",
    metaGuidePick: "如果您管理多个主页，Antcore 会在这里让您选择要连接的主页。",
    metaGuideFeatureUnavailable: "如果 Meta 显示 Feature unavailable，请联系 Antcore 支持，然后再重新连接。",
    metaGuideGrant: "授予 Meta 显示的全部权限。缺少权限（例如 pages_messaging）意味着消息/评论无法同步——请重新连接并授予。",
    metaGuideVerify: "连接后，检查渠道是否显示已连接及您的主页/账户名称。未选择主页的登录不算已连接。",
    metaGuideOpenSettings: "打开 Meta Business Settings",
    metaGuideOpenApps: "打开 Meta for Developers",
    metaGuideContinue: "继续前往 Meta",
    metaConnecting: "正在连接 Meta",
    metaConnectingHint: "正在打开 Meta 登录 — 请稍候，不要关闭此窗口。",
    connectingGoogle: "正在连接 Google",
    googleCalendarExpired: "Google 日历连接已过期——请重新连接 Google 日历以恢复同步。",
    googleCalendarLastSync: "上次同步",
    googleCalendarTestingNote: "Google 验证完成前（Testing 模式），Google 约 7 天后会让连接过期。重新连接即可恢复同步；AntcoreAI 里的预约不受影响。",
    googleCalendarSyncFailed: "Google 日历同步失败——请点 Sync now 重试，若持续失败请重新连接 Google 日历。",
    reconnectGoogleCalendar: "重新连接 Google 日历",
    googleConnectingHint: "请在 Google 弹窗中完成登录 — 关闭弹窗后这里会自动更新。",
    connectPopupBlocked: "弹窗被拦截 — 请允许 antcore.ai 的弹窗，然后重试。",
    metaConnectFailed: "无法打开 Meta 登录。",
    metaPickTitle: "选择主页",
    metaPickBody: "Meta 为此登录返回了多个主页。请选择要连接到本公司的主页。",
    metaPickEmpty: "没有返回主页。请再次点击连接，并在 Meta 中选择您的业务和主页。",
    metaPickFailed: "主页选择已过期。请再次点击连接。",
    metaPickTimeout: "这比平时花更长时间。您的主页可能已连接——关闭此窗口，刷新仪表板查看，或再次点击连接。",
    metaSaving: "正在保存连接——同步将在后台继续",
    telegramToken: "机器人令牌",
    telegramWhy: "每家公司使用自己的 Telegram 机器人。这个令牌告诉 Antcore 要回复哪一个机器人。",
    telegramHow: "在 Telegram 打开 @BotFather，发送 /newbot，给机器人起名，然后复制它给出的令牌。",
    telegramAfter: "粘贴到这里并保存。客户发给该机器人的消息，由本公司的聊天机器人回复。",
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
    marketIntro: "仅列出经管理员批准的真实专家。专家在 /expert 注册，批准后才会列出。",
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
    createVideo: "创建视频任务",
    videoJobs: "视频任务",
    videoNote: "连接平台视频密钥，将 Video generation 指定给引擎，然后创建任务。",
    voiceJobs: "语音任务",
    voiceTitle: "语音标题",
    voicePrompt: "要朗读的稿",
    createVoice: "保存语音任务",
    voiceNote: "连接平台语音密钥，指定 Voice & audio，然后创建语音任务。",
    socialTabPosts: "帖子",
    socialTabComments: "评论",
    socialTabAutomation: "自动化",
    engineJobsMoved: "视频任务和语音任务是社交发布里的标签。",
    refreshJob: "刷新",
    jobPosted: "已发布",
    jobPending: "待处理",
    jobFailed: "失败",
    jobColTitle: "标题",
    jobColPrompt: "提示",
    jobColStatus: "状态",
    jobColDetails: "详情",
    openVideo: "打开视频",
    openAudio: "打开音频",
    oneCommand: "一条指令",
    oneCommandHint: "15s video and post Monday to Wednesday",
    oneCommandRun: "运行",
    crmInbox: "WhatsApp 收件箱",
    crmInboxIntro: "客户向诊所号码发消息。员工在此通过同一个 Meta 号码回复。转人工时机器人会暂停。",
    crmIntegration: "CRM 集成",
    selectLead: "选择潜在客户",
    replyPlaceholder: "以诊所身份回复（同一 WhatsApp 号码）",
    resumeBot: "恢复机器人",
    handoverBadge: "转人工",
    pendingBookingsBadge: "等待确认的预约",
    handoverStays: "此对话会留在员工这边，直到点击恢复机器人。",
    bookedChip: "已预约",
    stampCard: "印章卡",
    stampEvent: "活动",
    stampGoal: "印章",
    stampMonth: "月份",
    stampAdd: "添加",
    stampAddCard: "添加印章卡",
    stampCardAdded: "印章卡已添加",
    stampStampAdded: "已加一章",
    applyStamp: "发放印章卡",
    viewStamp: "查看印章卡",
    stampActive: "使用中的印章卡",
    stampCardHistory: "印章卡记录",
    stampNoActive: "没有使用中的印章卡。",
    stampNoHistory: "还没有印章卡记录。",
    stampRedeemedOn: "兑换于",
    stampSwipe: "左右滑动查看更多卡片",
    stampMoreCards: "更多卡片",
    stampReward: "奖励",
    stampStatus: "状态",
    stampReadyToRedeem: "可以兑换了",
    stampToGo: "还差 {n} 个印章",
    stampPrevCard: "上一张印章卡",
    stampNextCard: "下一张印章卡",
    stampAlreadyActive: "已在使用中",
    stampRemove: "移除",
    stampRemoveCard: "移除印章卡",
    stampRemoveConfirm: "移除这位顾客的{name}印章卡？它会从使用中的卡片中消失。印章卡历史记录不能删除。",
    stampCardRemoved: "印章卡已移除",
    stampNoActiveHint: "点击上方 + 添加印章卡，它会显示在这里。",
    stampNoEvent: "还没有印章活动。",
    stampCustomerEmpty: "这位顾客还没有印章活动。",
    promoExpired: "已过期",
    promoCategory: "类别",
    promoBirthday: "生日促销",
    promoGeneral: "一般促销",
    promoStamp: "印章卡促销",
    promoOther: "其他",
    addStamp: "加一章",
    redeemStamp: "兑换",
    stampClaimed: "已领取",
    stampHistory: "印章记录",
    stampClaimHistory: "领取记录",
    stampRedeemed: "已兑换",
    stampChop: "盖章",
    phoneBook: "用通话预约",
    phoneCaller: "来电号码",
    phoneTranscript: "通话内容",
    promotions: "促销活动",
    promoTitle: "标题",
    promoDetails: "详情",
    promoDescription: "说明",
    promoRemarks: "备注",
    promoRemarksHint: "只保存在促销上，不会发给客户。",
    promoScheduleBox: "排期？",
    promoDateRequired: "请选择开始日期和结束日期。",
    promoStartRequired: "请选择开始日期。",
    promoStartFuture: "开始日期必须是将来的日期。",
    promoEndFuture: "结束日期必须是将来的日期。",
    promoDateFuture: "开始和结束都必须是将来的日期。",
    promoDateOrder: "结束日期必须晚于开始日期。",
    promoEdit: "编辑",
    promoEditTitle: "编辑促销活动",
    promoAddSchedule: "添加促销活动并排期",
    promoStarts: "开始",
    promoEnds: "结束",
    addPromo: "添加促销活动",
    deactivate: "停用",
    noLeads: "还没有潜在客户。",
    leadType: "类型",
    tags: "标签",
    intakeIntro: "当客户表现出兴趣或想预约时，机器人会按此顺序在 WhatsApp 上询问这些问题。每条回复都保存在该客户的记录上。",
    questionsTitle: "问题",
    handoverTitle: "转接人工规则",
    questionLabel: "在 WhatsApp 上提出的问题",
    required: "必填",
    phrases: "短语，用逗号分隔",
    medical: "医疗",
    addRow: "添加",
    deleteSelected: "删除所选",
    selectRecordToDelete: "请选择一条记录以删除",
    selectRecordToDeactivate: "请选择一条记录以停用",
    moveUp: "上移",
    moveDown: "下移",
    saved: "已保存",
    answers: "已保存的回答",
    knowledgeIntro: "为本公司添加最新事实。输入的笔记，以及 PDF、Word 文件或照片中的文字，会存入知识库。原始文件会保留，之后可以下载。",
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
    knowledgeDelete: "删除",
    knowledgeDownload: "下载",
    knowledgeBadgeText: "TEXT",
    knowledgeBadgeFile: "FILE",
    knowledgeExtracting: "EXTRACTING",
    knowledgeFailed: "FAILED",
    knowledgeChunk: "{n} 条",
    knowledgeChunks: "{n} 条",
    knowledgeAdded: "添加于 {date}",
    knowledgeColType: "类型",
    knowledgeColStatus: "状态",
    knowledgeColDetails: "详情",
    knowledgeColChunks: "分块",
    knowledgeColDate: "添加日期",
    knowledgeNewest: "最新在前",
    knowledgeOldest: "最早在前",
    knowledgeParts: "{n} 部分",
    knowledgeShow: "显示全部",
    knowledgeHide: "收起",
    knowledgeSelectAll: "全选",
    knowledgeCount: "已包含 {n} / {max}",
    knowledgeCountPaid: "已存储 {n} 条 · VIP",
    knowledgeSubscribe: "升级方案",
    knowledgeLimit: "请再订阅。知识库已满。",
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
    crmTagsDragHint: "拖动手柄可调整标签顺序。",
    promoSchedule: "促销活动",
    campaigns: "WhatsApp 活动",
    ads: "管理广告",
    adsPageTitle: "管理广告",
    adsPageIntro: "创建、编辑、暂停和恢复你的 Facebook 和 Instagram 广告。新广告默认暂停 — 你确认前不会花钱。", adsCreateButton: "创建广告", adsAccountLabel: "广告账户",adsDetailOverview:"表现概览",adsDetailRange:"日期范围",adsDetailLoading:"加载中…",adsDetailVideoPlays:"视频播放",adsDetailAvgPlay:"平均播放时长",adsDetailHook:"Hook 率",adsDetailHold:"Hold 率",adsDetailWatch:"观看时长",adsDetailDailySpend:"每日花费",adsDetailNoDaily:"此日期范围没有每日数据。",adsDetailActivity:"活动历史",adsDetailNoActivity:"Meta 没有提供此项目的活动历史。", adsConnectNote: "连接 Facebook 后即可在此管理广告。", adsConnectButton: "连接 Facebook", adsCreateNote: "新广告系列默认暂停。你确认前不会花钱。", adsResultsNote: "结果：过去 30 天", adsColName: "名称", adsColStatus: "状态", adsColBudget: "预算", adsColSchedule: "排期", adsColResults: "结果", adsColSpend: "花费", adsColImpressions: "展示", adsColClicks: "点击", adsColActions: "操作", adsDuplicate: "复制", adsEmpty: "这里还没有内容。", adsPerDay: "/天", adsSearch: "按名称搜索", adsColumns: "列", adsColOnOff: "开 / 关", adsColDelivery: "投放状态", adsColReach: "覆盖人数", adsColFrequency: "频次", adsColCostPerResult: "单次结果成本", adsColAmountSpent: "已花费金额", adsColEnds: "结束", adsColCpm: "CPM", adsColLinkClicks: "链接点击", adsColShopClicks: "商店点击", adsColCpcLink: "CPC（单次链接点击成本）", adsColCtrLink: "CTR（链接点击率）", adsColClicksAll: "点击（全部）", adsColCostPerClick: "单次点击成本", adsColLandingPageViews: "落地页浏览量", adsWizTabNew: "创建新广告系列", adsWizTabExisting: "新建广告组或广告", adsWizBuyingType: "购买类型", adsWizAuction: "竞价", adsWizAuctionDesc: "最常用的买广告方式。你设预算，Meta 帮你找最合适的受众。", adsWizObjective: "目标", adsWizObjAwareness: "知名度", adsWizObjAwarenessDesc: "让尽可能多的人看到你的广告。", adsWizObjTraffic: "流量", adsWizObjTrafficDesc: "把人带到你的网站或 WhatsApp。", adsWizObjEngagement: "互动", adsWizObjEngagementDesc: "获得更多点赞、评论、分享和消息。", adsWizObjLeads: "线索", adsWizObjLeadsDesc: "收集对你的优惠有兴趣的人的咨询。", adsWizObjApp: "应用推广", adsWizObjAppDesc: "让更多人安装或使用你的应用。", adsWizObjSales: "销量", adsWizObjSalesDesc: "找到更可能向你购买的人。", adsWizStepCampaign: "广告系列", adsWizStepAdset: "广告组", adsWizStepAd: "广告", adsWizStepReview: "检查", adsWizChooseCampaign: "选择广告系列", adsWizChooseAdset: "选择广告组（可选）", adsWizNewAdset: "创建新广告组", adsWizAdsetName: "广告组名称", adsWizLocation: "地点", adsWizAgeFrom: "年龄从", adsWizAgeTo: "年龄到", adsWizGender: "性别", adsWizGenderAll: "全部", adsWizGenderFemale: "女性", adsWizGenderMale: "男性", adsWizPlacements: "版位", adsWizUsingAdset: "使用你选择的广告组，受众和排期保持不变。", adsWizAdName: "广告名称", adsWizAdText: "广告文案", adsWizHeadline: "标题", adsWizCta: "按钮", adsWizCtaLearnMore: "了解更多", adsWizCtaShopNow: "立即购买", adsWizCtaSignUp: "注册", adsWizCtaSendMessage: "发送消息", adsWizWhatsapp: "WhatsApp 号码", adsWizLink: "网站链接", adsWizReviewNote: "所有内容都以暂停状态创建。你开启并确认前不会花钱。", adsWizBack: "返回", adsWizContinue: "继续", adsWizCreatePaused: "创建（暂停）", adsWizBudgetType: "预算类型", adsWizDailyBudget: "每日预算", adsWizLifetimeBudget: "总预算（需要结束日期）", adsWizInterests: "兴趣（可选）", adsWizInterestsHint: "搜索兴趣，例如护肤、健身", adsWizDestination: "希望人们去哪里？", adsWizDestWebsite: "网站", adsWizDestPage: "Facebook 主页", adsWizDestLeadForm: "线索表单", adsWizSalesNote: "销量广告需要网站或 WhatsApp 目的地，人们才能购买或咨询。", adsWizAppNote: "在你的应用连接到 Meta 之前，应用推广需要用应用商店链接作为网站目的地。", adsWizExistingPost: "使用现有帖子（可选）", adsWizNewCreative: "写一条新广告", adsWizImage: "广告图片（可选）", adsWizUploading: "正在上传图片…", adsWizNoLeadForm: "找不到线索表单。请先在 Meta 创建一个，再回来。", adsWizPreview: "预览", adsWizSponsored: "赞助内容", adsWizUpdateAudience: "更新受众（地点、年龄、性别、版位）", adsOngoing: "持续投放", adsUsingAdsetBudget: "使用广告组预算", adsSelected: "已选", adsSelectAll: "全选", adsNoMatch: "没有广告符合你的搜索。", adsBulkEditNote: "为所有已选项设置相同的每日预算。", adsBulkFailed: "无法更新，请重试。", adsRangeToday: "今天", adsRangeYesterday: "昨天", adsRange7: "过去 7 天", adsRange30: "过去 30 天", adsRange90: "过去 90 天", adsRangeThisMonth: "本月", adsRangeLastMonth: "上月", adsDeliveryActive: "投放中", adsDeliveryOff: "已关闭", adsDeliveryReview: "审核中", adsDeliveryIssue: "有问题", adsDeliveryDisapproved: "未批准", adsResultLeads: "线索", adsResultMessaging: "消息对话", adsResultLinkClicks: "链接点击", adsResultPurchases: "购买", adsResultRegistrations: "注册", adsResultViews: "视频观看", adsResultEngagement: "互动",
    analyticsAdsManageInMarketing: "在营销中管理广告",
    campaignsShort: "活动",
    createCampaign: "创建活动",
    calendar: "预约日历",
    catalog: "目录",
    catalogHint: "业务类型（服务 / 零售 / 混合）、服务菜单、产品和订单——都在目录一个地方。",
    branches: "分店",
    promoScheduleIntro: "通过诊所 WhatsApp 号码发送已核实的促销。可选每月某一天、自定义间隔、指定日期，或按兴趣匹配。",
    promoSchedulePick: "促销活动",
    promoScheduleMode: "发送时间",
    promoScheduleMonthly: "每月",
    promoScheduleEvery: "每 N 天",
    promoScheduleOnce: "指定日期",
    promoScheduleInterest: "兴趣匹配",
    promoScheduleBirthday: "生日月份",
    promoScheduleBirthdayHint: "本月只发送一次，对象是生日在本月的客户。马来西亚身份证的前六位会写入出生月份。",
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
    promoScheduleNone: "还没有促销活动。",
    promoScheduleLast: "上次运行",
    promoSent: "促销",
    reminderSent: "提醒",
    bookings: "预约",
    bookingEmpty: "还没有预约。",
    bookingConfirm: "确认",
    bookingReject: "拒绝",
    bookingConfirmed: "已确认",
    bookingRejected: "已拒绝",
    bookingWaiting: "等待团队处理",
    bookingExpired: "已过期",
    bookingConfirmedNote: "已确认。客户已在同一对话中收到通知。",
    bookingRejectedNote: "已拒绝。客户已在同一对话中收到通知。",
    bookingName: "姓名",
    bookingContact: "联系方式",
    bookingIc: "身份证",
    icShow: "显示",
    icHide: "隐藏",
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
    searchUsername: "搜索用户名或联系方式",
    filterAll: "全部",
    clearFilter: "清除",
    noSessionsMatch: "没有符合此筛选的会话。",
    capturedData: "已采集资料",
    cacheHit: "缓存命中",
    deliveryFailed: "未送达",
    deliveryMock: "未送达 — mock Meta 已开启",
    deliveryRetry: "重试发送",
    deliveryDelivered: "已送达 ✓",
    deliveryRead: "已读 ✓✓",
    rateGood: "好的回复",
    rateBad: "差的回复",
    rateReasonModel: "模型问题",
    rateReasonKnowledge: "知识 / RAG",
    rateKnowledgeOnly: "已记为知识问题 — 不改模型路由。请更新知识库 / RAG 文档。",
    rateModelScored: "计入模型路由",
    noConversations: "还没有对话。",
    handedToHuman: "已转人工",
    conversationReply: "回复客户",
    conversationSend: "发送",
    conversationHandOver: "转给人工",
    conversationHandBack: "交回机器人",
    conversationReplying: "正在发送",
    conversationAgent: "客服",
    conversationNoAgent: "没有客服",
    conversationChooseAgent: "选择客服",
    conversationGenerate: "生成回复",
    conversationGenerating: "正在生成",
    conversationInterest: "感兴趣的疗程",
    conversationTime: "首选时间",
    totalLeads: "潜在客户总数",
    dashView: "查看",
    dashDetailEmpty: "这里暂时没有内容。",
    dashOpenCrm: "打开 CRM",
    dashOpenChat: "打开聊天",
    dashOpenSocial: "打开 Social Publisher",
    dashOpenPromo: "打开 Promo event",
    dashOpenBilling: "打开 Settings & Billing",
    dashOpenBookings: "打开 Booking requests",
    dashLoading: "加载中…",
    conversion: "转化",
    conversionBasis: "已转化 / 潜在客户",
    aiToday: "今日 AI 操作",
    todayOps: "今天",
    todayZone: "吉隆坡时间",
    todayBookings: "今天的预约",
    todayHandovers: "开放的转人工",
    todayHandoverHint: "目前仍开放",
    todayPosts: "今天排期的帖子",
    todayVideos: "今天的视频任务",
    todayStamps: "今天的印章",
    todayAi: "今天的 AI 回复",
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
    tokenUsageTitle: "Token 用量",
    tokenUsageSubtitle: "机器人回复、缓存与预估成本（Asia/Kuala_Lumpur）",
    tokenUsagePerReply: "每回复 Token",
    tokenUsageToday: "今天",
    tokenUsageTotal: "Token 总数",
    tokenUsageReplies: "条回复",
    tokenUsageCache: "缓存命中",
    tokenUsageDeterministic: "免 LLM",
    tokenUsageCost: "预估成本",
    tokenUsageClarifyHandover: "澄清 / 转人工",
    tokenUsageByIntent: "按意图",
    tokenUsageByModel: "按模型",
    tokenUsageAlert: "今天 Token 用量比 7 天平均高出 30% 以上 — 请检查异常。",
    tokenUsageEstimateNote: "成本是按可配置的各服务商价格估算，并非账单。",
    tokenUsageRerankTitle: "Rerank（仅复杂问题）",
    tokenUsageRerankAuxiliary: "辅助 · 估算 · 不计入 LLM token/成本",
    tokenUsageRerankEnabled: "Rerank 已启用",
    tokenUsageRerankDisabled: "Rerank 未配置",
    tokenUsageRerankZeroNote: "0 次调用表示此期间没有复杂或低置信度回复触发 rerank — 简单回复会跳过。计量自 2026 年 12 月 27 日开始；更早的回复显示 0。",
    analyticsAdNote: "在广告账户连接之前，曝光和点击保持为 0。",
    analyticsTrend: "月收入趋势",
    analyticsWeekly: "每周",
    analyticsMonthly: "每月",
    analyticsQuarterly: "每季",
    analyticsNoRevenue: "此期间没有已存储的收入。",
    analyticsReports: "AI 生成的报告",
    analyticsNoReports: "还没有已存储的报告。",
    analyticsReportsExplain: "根据你的真实 SEO、GEO、商家资料、社交、广告、漏斗和聊天数据生成的老板报告。每周一早上 8 点自动生成。",
    analyticsReportGenerate: "生成报告",
    analyticsReportGenerating: "正在生成报告…",
    analyticsReportOpen: "打开",
    analyticsReportDelete: "删除",
    analyticsReportDeleteAsk: "删除这份报告？",
    analyticsReportWeekly: "每周自动",
    analyticsReport: "报告",
    analyticsDownload: "下载",
    analyticsSeo: "Google SEO 表现",
    analyticsGeo: "GEO — AI 可见度",
    analyticsGeoScore: "AI 可见度分数",
    analyticsGeoNoData: "尚未记录 GEO 检查 — 团队记录真实的 ChatGPT / Gemini / Perplexity 检查后才会显示分数，不会编造数据。",
    analyticsGeoMention: "提及率",
    analyticsGeoCitation: "引用率",
    analyticsGeoQueries: "跟踪查询",
    analyticsGeoReadiness: "实体 / FAQ / 结构化数据就绪度",
    analyticsGeoRecommendations: "建议",
    analyticsGeoAddCheck: "记录检查",
    analyticsGeoImport: "导入 CSV",
    analyticsGeoQueryPlaceholder: "提问内容，例如 吉隆坡最好的诊所",
    analyticsGeoMentioned: "被提及",
    analyticsGeoCited: "被引用（来源链接）",
    analyticsGeoSave: "保存检查",
    analyticsGeoCsvHint: "CSV 行：engine,query,mentioned,cited,position,sourceUrl",
    analyticsGeoAuto: "自动检查（API）",
    analyticsGeoAutoNote: "Antcore 用你的跟踪问题询问 ChatGPT / Gemini / Perplexity API 和 You.com 马来西亚搜索，从真实结果记录提及/引用/排名（显示模型+日期）。API 回答可能与消费者 app 不同 — 手动检查仍是准绳。You.com 结果按问题每周缓存；免费额度注册后 60–90 天过期，准备好用时再领取。",
    analyticsGeoYouCom: "You.com 马来西亚搜索",
    analyticsGeoMentionedShort: "提及",
    analyticsGeoCitedShort: "引用",
    analyticsGeoBestRank: "最佳排名",
    analyticsGeoCompetitors: "排名竞争对手",
    analyticsGeoRunNow: "立即运行检查",
    analyticsGeoRunning: "正在运行检查…",
    analyticsGeoRunningHint: "次 AI 调用 — 可能需要一分钟，请稍候",
    analyticsGeoRerunConfirm: "GEO 检查今天已运行。立即重新运行？",
    analyticsGeoSavingQueries: "保存中…",
    analyticsGeoLastRun: "上次运行",
    analyticsGeoTrackedQueries: "跟踪问题（每行一个，最多 10 个）",
    analyticsGeoSaveQueries: "保存问题",
    analyticsGeoWeekly: "每周自动运行（周一凌晨 12 点）",
    analyticsGeoTrend: "提及趋势（按周）",
    telemetry: "遥测日志",
    telemetryTitle: "遥测日志",
    telemetryIntro: "RQI 和 RPO 是我们自己的 API。HTTP_REQ 和 HTTP_RES 是调用外部 API。操作名是 API 名称。",
    telemetryEmpty: "暂无遥测记录。",
    telemetryLoadingMore: "正在加载更多…",
    telemetryFilters: "筛选",
    telemetryCompany: "公司",
    telemetryCompanyPlaceholder: "筛选公司（空=全部）",
    telemetryAllCompanies: "全部公司",
    telemetryEventType: "事件类型",
    telemetryModule: "模块",
    telemetryWhen: "时间",
    telemetryAction: "操作",
    telemetryActor: "操作者",
    telemetryResource: "资源",
    telemetryMethod: "方法",
    telemetryStatus: "状态",
    telemetryDetail: "详情",
    telemetrySummary: "摘要",
    telemetrySummaryHint: "摘要列表 — 点击一行查看 payload 详情。",
    telemetryOpenDetail: "打开详情",
    telemetryDetailTitle: "遥测详情",
    telemetryOperation: "操作名",
    telemetryPayload: "Payload",
    telemetryId: "Id",
    telemetryMessageId: "消息 ID",
    telemetryDeviceIp: "设备 IP",
    telemetryErrorCode: "错误码",
    telemetryErrorReason: "错误原因",
    telemetryErrorSource: "错误来源",
    telemetryAll: "全部",
    telemetryUsername: "用户名",
    telemetryUsernamePlaceholder: "筛选用户名",
    telemetryFrom: "开始",
    telemetryTo: "结束",
    analyticsSeoOff: "尚未连接 Google Search Console。",
    analyticsConnectGoogle: "连接 Google",
    analyticsReconnectGoogle: "重新连接",
    analyticsDisconnectGoogle: "断开连接",
    analyticsGoogleConnected: "已连接 Google",
    analyticsConnectedAs: "已连接账号",
    googleIntegrationSubtitle: "原有的 Google 连接（Search Console 与 YouTube 只读）。Analytics 的 SEO 与商家档案现已使用各自的连接。",
    googleCalendarTitle: "Google Calendar",
    googleBusinessSeoTitle: "Google Business + SEO",
    googleCalendarSubtitle: "预订同步到 Google Calendar",
    googleBusinessSeoSubtitle: "Search Console (SEO) · 商家档案",
    googleCalendarPanelSubtitle: "连接 Google Calendar，已确认预订会出现在那里，忙碌时段也会挡住新预订。这不会影响 Google Business + SEO。",
    googleBusinessSeoPanelSubtitle: "一起连接 Search Console 和商家档案，用于 SEO 和你的 Maps/搜索列表。这不会影响 Google Calendar。",
    googleConnectCalendar: "连接 Google Calendar",
    googleConnectBusinessSeo: "连接 Google Business + SEO",
    googleReconnectCalendar: "重连 Google Calendar",
    googleReconnectBusinessSeo: "重连 Google Business + SEO",
    googleCalendarDisconnectConfirm: "断开 Google Calendar？Google Business + SEO 会保持连接。",
    googleBusinessSeoDisconnectConfirm: "断开 Google Business + SEO？Google Calendar 会保持连接。",
    googleGroupTestingNote: "Google 验证未完成期间（Testing 模式），连接约 7 天过期。重连这张卡只恢复这张卡，另一张 Google 卡不受影响。",
    googleFeatureCalendar: "预订日历",
    googleFeatureCalendarDesc: "把已确认预订推送到 Google Calendar，并屏蔽忙碌时段。",
    googleFeatureSeo: "Search Console (SEO)",
    googleFeatureSeoDesc: "网站在 Google 搜索的表现，用于 Analytics SEO。",
    googleFeatureGbp: "商家档案",
    googleFeatureGbpDesc: "Maps/搜索列表的评分、评论、浏览和来电。",
    googleNeedsReconnect: "需要重连",
    googleManageInDashboard: "在 Dashboard 管理",
    reconnect: "重新连接",
    googleViewStatus: "查看状态",
    googleNotConfigured: "服务器尚未设置 Google 连接。",
    manageConnection: "管理连接",
    googleLegacySource: "旧连接",
    googleConnectFailed: "无法更新 Google 连接 \u2014 只有公司 owner/admin 可以管理。",
    analyticsAccountUnknown: "已连接 — 账号未知，重新连接即可显示是哪个 Google 账号。",
    analyticsSeoExplain: "SEO = 你的网站在 Google 搜索里的表现：点击、曝光、CTR、平均排名和热门搜索词/页面，来自 Google Search Console，每日凌晨 12 点更新。",
    analyticsGbpExplain: "你的 Google 地图/搜索商家资料：评分、评论、浏览、来电、路线请求和热门搜索词。每日凌晨 12 点更新。",
    analyticsGeoExplain: "GEO = AI 助手（ChatGPT、Gemini、Perplexity）有没有提到和引用你的商家 — 和 Google 搜索 SEO 是两回事。",
    analyticsSocialTitle: "社交洞察 — Facebook & Instagram",
    analyticsSocialExplain: "最近 30 天对比前 30 天的浏览、关注、互动和访问，来自 Meta，每日凌晨 12 点更新。",
    analyticsSocialRefresh: "刷新",
    analyticsSocialConnected: "已连接",
    analyticsSocialNotConnected: "未连接",
    analyticsSocialHistorical: "未连接 · 历史数据",
    analyticsSocialSynced: "已同步",
    analyticsSocialFollowers: "粉丝",
    analyticsSocialPermissionMissing: "部分数字缺失 — 请重新连接 Facebook 并允许 Meta 要求的所有项目。",
    analyticsSocialNoData: "还没有同步 insights — 点刷新。",
    analyticsSocialConnectHint: "连接 Facebook（Instagram 一起连接）来同步 insights。",
    analyticsSocialPrev30: "前30天",
    analyticsSocialTrend: "浏览趋势（30天）",
    analyticsSocialNoTrend: "还没有每日趋势 — 点刷新。",
    analyticsSocialAudience: "受众", analyticsSocialGender: "性别", analyticsSocialAge: "年龄",
    analyticsSocialWomen: "女性", analyticsSocialMen: "男性",
    analyticsSocialTopCities: "热门城市", analyticsSocialTopCountries: "热门国家",
    analyticsSocialTopPosts: "热门帖子与 Story（30天）", analyticsSocialViews: "浏览",
    analyticsSocialReach: "触达", analyticsSocialInteractions: "互动",
    analyticsSocialClicks: "点击", analyticsSocialSaved: "收藏", analyticsSocialShares: "分享",
    analyticsSocialReplies: "回复", analyticsSocialOpenPost: "打开帖子",
    analyticsSocialStoryExpired: "Story 已过期 · 已保存数据",
    analyticsSocialStale: "上次同步快照", analyticsSocialSyncing: "同步中…",
    analyticsSocialViewsBreakdown: "浏览拆分", analyticsSocialOrganic: "自然流量",
    analyticsSocialAds: "广告流量", analyticsSocialViewsBreakdownUnavailable: "Meta 尚未返回此主页的自然 vs 广告拆分。上面的总浏览量仍包含两者。", analyticsSocialViewsBreakdownTotalNote: "来自 Meta 的 30 天总量；未返回每日拆分。", analyticsSocialPartialSync: "部分可选指标目前无法从 Meta 获取；显示的数字是最新的。", analyticsSocialViewsBreakdownPostsNote: "来自近 30 天发布的帖子（终身浏览量）；Meta 未返回主页级拆分。", analyticsSocialWatchTime: "观看时长",
    analyticsSocial3sViews: "3 秒视频浏览", analyticsSocialFormats: "热门内容格式",
    analyticsSocialPublished: "已发布", analyticsSocialFormatNote: "来自最近 30 天同步的帖子。",
    analyticsSocialSyncTimeout: "同步比平时久 — 后台继续进行，稍后再打开 Analytics。",
    analyticsSocialPostEngagements: "帖子参与", analyticsSocialEngagementsNote: "含点击与视频播放；与 Suite 内容互动不同",
    analyticsSocialLinkClicks: "链接点击", analyticsSocialLinkClicksNote: "最近30天发布的帖子，终身累计",
    analyticsSocialViewers28: "28天独立观看者", analyticsSocialViewersPeriod: "期间独立观看者",
    analyticsSocialViewersDailySum: "每日独立观看者相加 — 刷新获取期间独立数",
    analyticsSocialContacts: "消息联系人", analyticsSocialNewContacts: "新联系人",
    analyticsSocialNewContactsCard: "新消息联系人", analyticsSocialMessageOrders: "消息订单",
    analyticsSocialContactsWithOrders: "有订单的联系人", analyticsSocialMessagingConnections: "可发消息的人",
    analyticsSocialContactsNote: "部分联系人数字仅在 Meta Business Suite 中提供。",
    analyticsSocialAudienceTrends: "受众趋势", analyticsSocialFollows: "新增关注", analyticsSocialUnfollows: "取消关注",
    analyticsSocialNetFollows: "净关注", analyticsSocialMessagingContacts: "消息联系人（新）",
    analyticsSocialFollowersLifetime: "粉丝（终身）", analyticsSocialReturningViewers: "回访观看者",
    analyticsSocialEngagedFollowers: "参与粉丝", analyticsSocialSuiteOnly: "仅 Meta Business Suite",
    analyticsAdsManageTitle: "管理广告", analyticsAdsManageNote: "新广告默认暂停。你确认前不会花钱。", analyticsAdsCreate: "创建广告系列（暂停）", analyticsAdsName: "广告系列名称", analyticsAdsDailyBudget: "每日预算 (RM)", analyticsAdsObjective: "目标", analyticsAdsPause: "暂停", analyticsAdsResume: "恢复", analyticsAdsEdit: "编辑", analyticsAdsSave: "保存", analyticsAdsCancel: "取消", analyticsAdsSample: "样本", analyticsAdsConfirmTitle: "开始花钱？", analyticsAdsConfirmBody: "这将启用广告，Meta 可能向你的广告账户收费。仅在你批准预算时继续。", analyticsAdsConfirmYes: "是，启用", analyticsAdsCampaigns: "广告系列", analyticsAdsAdsets: "广告组", analyticsAdsAds: "广告", analyticsAdsPaused: "已暂停", analyticsAdsActive: "投放中", analyticsAdsScheduled: "已排期", analyticsAdsRunning: "投放中", analyticsAdsEnded: "已结束", analyticsAdsScheduleStart: "开始", analyticsAdsScheduleEnd: "结束（自动暂停）", analyticsAdsScheduleNote: "排期（马来西亚时间）。Meta 会在结束时间自动停止投放。", analyticsAdsActivateOnSchedule: "按排期启用（可能花钱 — 需要确认）", analyticsSocialAdsTitle: "广告结果（过去30天）", analyticsSocialAdSpend: "花费", analyticsSocialAdSuggestion: "建议的下一则广告", analyticsSocialAdSuggestionBody: "推广一则 {format} 帖子（{views} 次浏览，你的最佳格式），目标为 {objective}。", analyticsSocialAdTopPost: "热门帖子：", analyticsSocialAdSuggestionNote: "仅为建议 — 未经你批准不会创建广告或花钱。", analyticsSocialAudienceTrendsNote: "部分受众数字仅在 Meta Business Suite 中提供。净关注 = 新增 − 取消。",
    analyticsGoogleOff: "未连接 Google",
    analyticsGoogleWaiting: "已连接 Google — 关键词数据即将显示",
    analyticsSeoKeywords: "已跟踪的关键词",
    usersTitle: "用户配置",
    chatTimeout: "聊天超时（分钟）",
    chatTimeoutHint: "客户静默多久后结束人工接管并交回机器人。默认 5 分钟。",
    loginKickout: "登录踢出（分钟）",
    loginKickoutHint: "已登录用户空闲多久后会被登出。默认 10 分钟。最短 5 分钟。",
    usersCompany: "公司",
    usersRole: "角色",
    usersPermission: "权限",
    usersCreate: "用户",
    usersCode: "代码",
    usersName: "姓名",
    usersLogin: "登录名",
    usersEmail: "电子邮件",
    usersPassword: "密码",
    usersSave: "保存",
    usersSaved: "已保存。",
    usersLocked: "拥有者和管理员保留全部页面。",
    usersEmpty: "这里还没有内容。",
    signedIn: "已登录",
    accountTitle: "用户详情", accountProfile: "个人资料", accountContactSection: "联系方式", accountBack: "返回",
    accountName: "姓名",
    accountEmail: "邮箱",
    accountUsername: "用户名",
    accountCompany: "公司",
    accountRole: "角色",
    accountContact: "联系电话 / WhatsApp",
    accountContactSave: "保存联系方式",
    accountContactSaved: "联系方式已保存。",
    accountSecurity: "安全", accountChangePassword: "更改密码", accountCurrentPassword: "当前密码", accountNewPassword: "新密码（至少 8 个字符）", accountPasswordChanged: "密码已更改。", account2fa: "双重验证", account2faOff: "尚未提供", accountSessions: "登录会话", accountSessionCurrent: "此设备", accountSignOutAll: "退出所有会话", accountNotifications: "通知偏好", accountNotifyEmail: "电子邮件通知", accountNotifyWhatsapp: "WhatsApp 通知", accountBillingContact: "账单联系人", accountBillingName: "账单联系人姓名", accountBillingEmail: "账单联系人邮箱", accountBillingPhone: "账单联系人电话", accountPreferences: "偏好设置", accountLanguage: "语言", accountTimezone: "时区", accountCurrency: "货币", accountSaveSettings: "保存设置", accountSettingsSaved: "设置已保存。",
    editPhoto: "编辑照片",
    editPhotoHint: "PNG、JPG、WEBP 或 GIF。不超过 3MB。",
    editPhotoCompany: "这是公司照片。本公司的每个人都会看到它。",
    usersColony: "群落",
    usersIndustry: "行业",
    usersIndustryChoose: "选择行业",
    colonySprout: "Sprout",
    colonySproutFor: "适合独立创始人和单店",
    colonySprout1: "1 个 AI 聊天机器人",
    colonySprout2: "3 个已连接渠道",
    colonySprout3: "每月内容日历",
    colonySprout4: "线索收件箱和基础 CRM",
    colonyGrove: "Grove",
    colonyGroveFor: "适合成长中的小团队品牌",
    colonyGroveTag: "最多人选择",
    colonyGrove1: "5 个个性不同的 AI 聊天机器人",
    colonyGrove2: "10 个已连接渠道",
    colonyGrove3: "漏斗搭建和跟进自动化",
    colonyGrove4: "每周表现报告",
    colonyCanopy: "Agency",
    colonyCanopyFor: "适合代理商和多门店集团",
    colonyCanopy1: "999 个聊天机器人和 50 个渠道",
    colonyCanopy2: "语音机器人和人类专家市场",
    colonyCanopy3: "白标客户报告",
    colonyCanopy4: "优先上手引导",
    billingTitle: "账单",
    billingSubtitle: "当前 {colony} — {status}。{mode} 新方案以 RM 计费。",
    billingModePlatform: "模式：平台 token（我们计量并计费）。",
    billingModeByok: "模式：byok token（你自己的密钥）。",
    planFree: "Free",
    planFreeFor: "入门 — 试用平台",
    planFree1: "1 个聊天机器人",
    planFree2: "20 条知识",
    planFree3: "1 个渠道",
    planFree4: "每月 50,000 token",
    planFree5: "仅平台 token",
    planSprout: "Sprout",
    planSproutFor: "单店诊所或店铺",
    planSprout1: "1 个聊天机器人",
    planSprout2: "200 条知识",
    planSprout3: "3 个渠道",
    planSprout4: "每月 500,000 token",
    planSprout5: "允许 BYOK",
    planGrove: "Grove",
    planGroveFor: "多门店中小企业",
    planGrove1: "5 个聊天机器人",
    planGrove2: "2,000 条知识",
    planGrove3: "10 个渠道",
    planGrove4: "每月 5,000,000 token",
    planGrove5: "允许 BYOK",
    planCanopy: "Agency",
    planCanopyFor: "代理商 / 企业",
    planCanopy1: "999 个聊天机器人",
    planCanopy2: "50,000 条知识",
    planCanopy3: "50 个渠道",
    planCanopy4: "每月 50,000,000 token",
    planCanopy5: "允许 BYOK",
    planDefault: "默认",
    planCurrent: "当前",
    planSwitch: "切换方案",
    billingSwitchTitle: "切换方案？",
    billingCurrentPlan: "当前方案",
    billingNewPlan: "新方案",
    billingDowngradeNote: "你仍有进行中的 {current} 订阅，直到 {date}。要从下个周期降级到 {target} 吗？在此之前你保留 {current}。",
    billingUpgradeNote: "以 {price} 升级到 {target}，结账后立即生效。",
    billingConfirmDowngrade: "下个周期降级",
    billingConfirmUpgrade: "立即升级",
    billingCancel: "取消",
    billingPendingDowngrade: "已安排在 {date} 切换到 {target}（{interval}）。在此之前 {current} 保持有效。现在不收费。",
    billingCancelPending: "取消待生效降级",
    billingStop: "取消订阅",
    billingStopTitle: "取消订阅？",
    billingStopNote: "你保留访问权限直到 {date}（当前周期结束），之后订阅停止。在此之前可随时恢复。",
    billingStopImmediate: "改为立即取消（访问立即停止）",
    billingStopConfirm: "周期结束时取消",
    billingStopConfirmNow: "立即取消",
    billingCancellingBanner: "订阅将于 {date} 停止。在此之前保留访问权限。",
    billingResume: "恢复订阅",
    billingHistory: "订阅历史",
    billingHistoryEmpty: "暂无成功付款记录。",
    billingManage: "管理订阅",
    billingManageLine: "更新银行卡、下载发票或取消。",
    billingPortal: "打开 Stripe 账单门户",
    billingMonthly: "按月",
    billingYearly: "按年",
    billingIntervalLabel: "计费周期",
    billingYearlySave: "按年省 {pct}%",
    billingMonthlyNote: "每月以 RM 计费。",
    billingYearlyNote: "显示每月价格；每年以 RM 计费一次。",
    billingPerMonth: "月",
    billingPerYear: "年",
    billingBilledMonthly: "按月计费",
    billingBilledYearly: "按年计费：{total}/年",
    billingCustom: "定制",
    billingContactSales: "联系销售",
    billingAgencyNote: "定制价格 — 联系我们",
    billingMoveToRm: "切换到 RM 价格",
    billingSwitchInterval: "切换周期",
    billingGrandfathered: "你使用的是 grandfathered 美元方案（{price}/月）。该价格保留到 {date} — 我们不会突然按新 RM 价格收费。切换到 RM 安排在周期结束时，届时你再完成结账。",
    billingGrandfatheredShort: "你当前价格：{price}/月（grandfathered）",
    billingMyrNotConfigured: "Stripe MYR 价格尚未设置。同步 Stripe 价格即可自动在 Stripe 创建 Sprout/Grove RM 价格 — 之后结账将真实以 RM 收费。",
    billingStripeSecretMissing: "Stripe 尚未设置：服务器缺少 STRIPE_SECRET_KEY。在服务器 .env 设置后重启，再同步 Stripe 价格。在此之前无法扣卡。",
    billingStripeMock: "Mock 支付模式已开启 (APP_MOCK_PAYMENT)。切换方案不扣卡。",
    billingStripeSync: "同步 Stripe 价格",
    billingStripeSynced: "Stripe MYR 价格已就绪。RM 结账已上线。",
    billingStripeSyncFailed: "Stripe 价格同步失败。检查服务器 Stripe 密钥后重试。",
    billingPendingCheckoutDue: "你切换到 {target}（{interval}）已到期。完成 RM 结账以继续使用 {target}；在此之前保留 {current}。",
    billingCompleteCheckout: "完成 RM 结账",
    billingCompleteCheckoutNote: "现在完成结账，以 {price} 开始 {target}。这是第一笔 RM 收费 — 此前没有收费。",
    billingPendingSwitchNote: "现在不收费。你保留 {current} 到 {date}。{target} 以 {price} 从下个周期开始；如需结账，届时你再完成。在此之前可随时取消此待生效切换。",
    billingConfirmPendingSwitch: "安排切换",
    chatHi: "你好，{name}。",
    chatHiPlain: "你好。",
    chatIsolated: "每个聊天机器人完全隔离 — 知识、聊天记录和缓存只属于那家诊所。整理得越多，它就越聪明。",
    chatThisMonth: "本月",
    chatTokensUsed: "已用 token",
    chatQuotaLine: "{colony} 方案配额的 {pct}%",
    chatCacheRate: "缓存命中率",
    chatServed: "{n} 条回答未调用 LLM",
    chatbotCount: "聊天机器人",
    chatYours: "你的聊天机器人",
    chatCreate: "+ 新建聊天机器人",
    chatLive: "LIVE",
    chatDraft: "DRAFT",
    chatChannelCount: "{n} 个渠道",
    chatChannelShared: "公司共用号码",
    chatUnanswered: "{n} 条未回答",
    chatKnowledge: "知识",
    chatCache30: "30 天缓存命中",
    chatMessages30: "30 天消息",
    chatBasics: "基本信息",
    chatBotName: "机器人名称（展示给客户）",
    chatNamePh: "例如 Luna from Glow Clinic",
    chatIndustry: "行业",
    chatIndustryPh: "例如 医美诊所",
    chatLanguage: "主要语言",
    chatProvider: "LLM 提供商",
    chatGreeting: "问候语",
    chatGreetingPh: "留空则使用默认",
    chatPersonality: "个性",
    chatVibe: "选择风格。随时可以更改。",
    chatContext: "额外业务背景（可选）",
    chatContextPh: "例如 我们只在周一至周六上午 10 点至晚上 7 点接受预约。",
    chatCreateTitle: "创建一个聊天机器人",
    chatCreateLead: "给机器人一个名字和语气。它有自己的问答缓存，与其他诊所隔离。",
    chatCancel: "取消",
    chatCreateBot: "创建聊天机器人",
    langEnglish: "English",
    langMalay: "Bahasa Malaysia",
    langMandarin: "普通话",
    langCantonese: "粤语",
    botGentle: "Gentle & Empathetic",
    botGentleDetail: "温和、耐心、轻声。最适合医疗、健康、咨询。",
    botProfessional: "Professional & Direct",
    botProfessionalDetail: "清楚、简短、像谈业务。最适合企业、法律、金融、顾问。",
    botPlayful: "Playful & Friendly",
    botPlayfulDetail: "健谈、有趣、会用表情。最适合餐饮、生活方式、时尚、年轻品牌。",
    botConfident: "Confident & Cocky",
    botConfidentDetail: "大胆、肯定、带点张扬。最适合奢侈、性能、高端生活方式品牌。",
    botCalm: "Calm & Trustworthy",
    botCalmDetail: "沉稳、让人安心、有耐心。最适合保险、医疗、金融服务。",
    botChatty: "Chatty & Warm",
    botChattyDetail: "以待客为先，记得客人。最适合酒店、餐厅、美容。",
    botExpert: "Expert & Technical",
    botExpertDetail: "产品知识深、表达精确、不说空话。最适合工程、汽车、专业设备。",
    botBrief: "简短直接",
    botBriefDetail: "少说几句。一个清楚的答案。不加闲聊。",
    botPleasing: "讨好型",
    botPleasingDetail: "好说话、语气暖。拒绝时放软，并尽量给顾客一个可以接受的是。",
    botSalesfriendly: "销售 · 亲切",
    botSalesfriendlyDetail: "讲清好处、问一个筛选问题、诚实处理异议、给出预约/定金下一步。",
    botSalesconsultant: "销售 · 顾问",
    botSalesconsultantDetail: "先了解需求与限制，比较合适选项，再推荐。",
    botSalescloser: "销售 · 成交",
    botSalescloserDetail: "自信地给出具体预约/定金选择。绝不制造假紧迫或施压。",
    botFriendly: "亲切",
    botFriendlyDetail: "温暖自然、不硬销，仍会引导到有用的下一步。",
    botMalaysia: "马来西亚风格",
    botMalaysiaDetail: "自然混合英文/马来文/Manglish，lah/ya 适度使用，绝不夸张模仿。",
    chatTonePreview: "语气预览 / 测试",
    chatTonePreviewNote: "仅为示例 — 不会发送给顾客。使用上方已选模式，即使尚未保存。",
    chatToneSamplePlaceholder: "输入示例顾客消息",
    chatTonePreviewButton: "预览回复",
    chatCharacter: "性格",
    chatCharacterLead: "可以多选。顾客听到的是这个语气。",
    chatCharacterSave: "保存性格",
    chatCharacterSaved: "性格已保存。新的回复会用它。",
    chatCharacterNone: "请先创建聊天机器人，再选择性格。",
    chatCharacterBot: "聊天机器人",
    soon: "Soon",
    digestTitle: "机器人学习日报",
    digestSummary: "{n} 项待审核：{u} 个未回答，{c} 个纠正。",
    digestOldest: "最久已等 {d} 天。",
    digestAllClear: "全部清完 — 没有待处理的纠正或未回答问题。",
    digestReview: "审核",
    digestDismiss: "今天不再显示",
    digestReviewTitle: "审核机器人学习",
    digestReviewLead: "批准后加入机器人知识库。未批准前不会学习任何内容。",
    digestUnanswered: "未回答",
    digestCorrection: "纠正",
    digestBotSaid: "机器人说：",
    digestAnswerPlaceholder: "写下正确答案…",
    digestApprove: "批准",
    digestReject: "拒绝",
    evalTitle: "机器人评估",
    evalLead: "用 golden 案例检查检索（Recall@k、nDCG）和 groundedness（回答数字 vs 证据）。每个案例会生成一条回答，会用模型 token。",
    evalRun: "运行评估",
    evalRunning: "运行中",
    evalCases: "案例",
    evalAllCases: "全部",
    evalPass: "通过",
    evalFail: "未通过",
    evalGatePass: "Gate 通过",
    evalGateFail: "Gate 未通过",
    evalSummary: "{passed}/{total} 个案例通过 · {scored} 个评估检索",
    evalNotScored: "未评估",
    evalCitation: "引用准确率",
    evalGrounded: "Grounded 率",
    evalAccuracy: "准确率",
    evalHandover: "转人工率",
    evalJudge: "LLM judge",
    evalHistoryNotSaved: "运行完成，但历史记录保存失败。",
    evalAnswer: "回答",
    evalExpected: "预期证据",
    evalRetrieved: "检索结果（最佳在前）",
    evalNoRetrieved: "没有检索到内容。",
    evalUnsupported: "无证据支持的数字",
    evalUngrounded: "数字无证据",
    evalHistory: "过往运行",
    evalNoHistory: "还没有评估记录。",
    traceWhy: "为什么这样回答",
    traceTitle: "为什么这样回答",
    traceStaffOnly: "仅员工可见 — 客户看不到。",
    traceNone: "这条消息没有记录检索 trace。",
    traceModel: "模型 / route",
    traceOutcome: "结果",
    traceConfidence: "置信度",
    traceKnowledgeVersion: "知识版本",
    traceBudget: "上下文预算",
    traceEvidence: "使用的证据（{n}）",
    traceCache: "来自 FAQ 缓存 — 这条消息没有运行知识检索。",
    traceGreeting: "问候回复 — 这条消息没有运行知识检索。",
    traceNoPassages: "这条回复没有证据段落进入 prompt。",
    traceEffective: "生效",
    traceKeywordHit: "关键词命中",
    traceNeighbor: "相邻 chunk",
    traceScores: "向量 {cos} · 关键词 {kw} · fused {score} · rerank {rerank}",
    traceMemoryUsed: "已使用的精选记忆 ({n})",
    traceMemoryBadge: "精选记忆",
    traceMemoryWins: "已确认事实，优先于知识文档被信任",
    memoryTab: "记忆",
    memoryTabKnowledge: "知识库",
    memoryTitle: "精选记忆",
    memoryExplain: "记忆 = 机器人优先信任的已确认事实。",
    memoryKnowledgeExplain: "知识库 = 机器人搜索的文档。",
    memorySeedNote: "自动起草建议：{n} 个等待中。批准前不会被信任。",
    memoryManualShow: "手动添加（可选）",
    memoryManualHide: "隐藏手动添加",
    memorySourceSetup: "来自业务设置",
    memorySourceCustomerChat: "来自客户对话",
    memorySourceBooking: "来自预约",
    memorySourceLead: "来自客户资料",
    custMemoryProposals: "自动起草建议 ({n})",
    custMemoryProposalRejected: "建议已拒绝。",
    memoryLead: "知识库 = 机器人搜索的文档。记忆 = 机器人优先信任的已确认事实。建议会从您的设置、知识库、纠正和对话自动起草——只需批准、编辑或拒绝。您无需从零编写记忆。",
    memoryShowHistory: "显示已替代 / 已删除",
    memoryCategory: "类别",
    memoryCatPolicies: "政策",
    memoryCatPricing: "价格备注",
    memoryCatServices: "服务",
    memoryCatTone: "语气 / 偏好",
    memoryCatOperations: "运营",
    memoryCatGeneral: "一般",
    memoryTitlePlaceholder: "事实标题，例如：营业时间",
    memoryContentPlaceholder: "当前事实，例如：每天 10am-7pm 营业，最后入场 6:30pm。",
    memoryEffective: "生效",
    memoryUpdated: "更新",
    memoryAdd: "添加记忆",
    memorySaving: "保存中",
    memorySaved: "记忆已保存。新回复会优先使用它。",
    memoryNoSensitive: "切勿在此存储身份证号码、卡资料、密码或客户医疗详情。",
    memoryEmpty: "暂无已确认记忆。批准上方的自动起草建议，机器人将优先信任该事实，胜过知识文档。",
    memorySuperseded: "已替代 — 机器人使用新版本",
    memoryDeleted: "已删除",
    memoryRetire: "停用（替代）",
    memoryRetired: "已停用。机器人不再使用此版本。",
    memoryDeleteConfirm: "删除此记忆？机器人将停止使用它。历史会保留作审计。",
    memoryDeletedNote: "记忆已删除。",
    memoryHistory: "版本历史",
    memoryEdit: "编辑记忆",
    memoryEditLead: "保存会创建新版本并替代旧版本。旧版本保留在历史中且不再使用。",
    memorySaveNewVersion: "保存为新版本",
    memorySourceManual: "手动",
    memorySourceCorrection: "纠正",
    memorySourceKnowledge: "知识库",
    memorySourceUnanswered: "未回答",
    memoryProposals: "记忆建议",
    memoryProposalsLead: "从业务设置、知识文档、员工纠正和未回答问题自动起草。批准、编辑或拒绝——批准前不会被信任。",
    memoryProposalsEmpty: "没有等待中的建议。",
    memoryProposalPlaceholder: "写下要记住的正确事实…",
    memoryApprove: "批准为记忆",
    memorySensitiveWarn: "包含敏感详情——保存前请移除。",
    digestMemoryProposals: "{n} 个记忆建议等待中——在查看或训练机器人 > 记忆中批准为精选记忆。{m} 个活跃记忆。",
    custMemoryTitle: "客户记忆",
    custMemoryLead: "从此客户的对话、预约和资料自动起草——批准、编辑或拒绝。客户从不编写此内容。仅在本业务已关联渠道间共享；绝不存储身份证、付款或医疗详情。",
    custMemoryEmpty: "暂无记忆记录。在下方添加偏好，或让机器人从对话中学习。",
    custMemoryShared: "在已关联渠道间共享",
    custMemoryChats: "{n} 次过往对话",
    custMemoryLastBooking: "上次预约",
    custMemoryFacts: "偏好（每行一个 键=值）",
    custMemoryLanguage: "首选语言",
    custMemoryStaffNote: "员工纠正备注",
    custMemoryStaffNotePlaceholder: "例如：偏好星期日，不是星期六",
    custMemoryBookingHistory: "预约历史摘要",
    custMemorySave: "保存记忆",
    custMemorySaved: "客户记忆已保存。",
    custMemoryOptOut: "退出记忆",
    custMemoryOptOutConfirm: "为此客户关闭记忆？已记住的偏好和预约历史将被清除。",
    custMemoryOptedOut: "此客户的记忆已关闭。机器人不会记住偏好或预约历史。",
    custMemoryOptedOutNote: "记忆已关闭并清除。",
    custMemoryOptIn: "重新开启记忆",
    custMemoryOptedIn: "记忆已重新开启。",
    custMemoryDelete: "删除记忆",
    custMemoryDeleteConfirm: "删除此客户在本业务的记忆？对话和预约会保留。",
    custMemoryDeleted: "客户记忆已删除。",
    usersFilter: "筛选",
    usersEdit: "编辑",
    usersDelete: "删除",
    usersCancel: "取消",
    usersActions: "操作",
    usersNew: "+ New",
    usersCreateAction: "创建",
    usersDeleteSelected: "删除所选",
    confirmDeleteTitle: "删除？",
    confirmDeactivateTitle: "停用？",
    confirmDeleteOne: "这将删除此行。",
    confirmDeleteMany: "这将删除 {n} 行。",
    confirmDeletePassword: "您的密码",
    confirmDeletePasswordHint: "输入密码以确认删除",
    confirmDeactivateOne: "这将停用此行。",
    confirmDeactivateMany: "这将停用 {n} 行。",
    confirmDeactivateCompanyOne: "这将停用此公司及其所有用户。",
    confirmDeactivateCompanyMany: "这将停用 {n} 家公司及其所有用户。",
    usersActivate: "启用",
    usersStatus: "状态",
    roleOwner: "拥有者",
    roleStaff: "员工",
    roleAdmin: "管理员",
    roleSuperuser: "超级用户",
    usersKeepOwner: "公司必须保留至少一位拥有者。",
    superuserPermissionKept: "无法删除 Antcore 超级用户权限。",
    superuserPermissionKeptNote: "已保留 Antcore 超级用户权限。"
  }
};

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
    case "mobile":
      return (
        <svg {...common}>
          <rect x="7" y="2" width="10" height="20" rx="2" />
          <path d="M11 18h2" />
        </svg>
      );
    case "onboarding":
      return (
        <svg {...common}>
          <path d="M5 12l4 4L19 6" />
          <path d="M3 20h18" />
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
    case "calendar":
      return (
        <svg {...common}>
          <rect x="3" y="5" width="18" height="16" rx="2" />
          <path d="M3 10h18M8 3v4M16 3v4" />
        </svg>
      );
    case "branches":
      return (
        <svg {...common}>
          <path d="M4 21V8l8-5 8 5v13" />
          <path d="M9 21v-6h6v6M12 8v.01" />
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
    case "campaigns":
      return (
        <svg {...common}>
          <path d="M21 11.5a8.5 8.5 0 0 1-12.4 7.5L3 21l2-5.4A8.5 8.5 0 1 1 21 11.5z" />
          <path d="M8.5 10.5h.01M12 10.5h.01M15.5 10.5h.01" />
        </svg>
      );
    case "ads":
      return (
        <svg {...common}>
          <circle cx="11" cy="13" r="7" />
          <circle cx="11" cy="13" r="3" />
          <path d="M11 13 19 5" />
          <path d="M15 5h4v4" />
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
    case "expertApprovals":
      return (
        <svg {...common}>
          <circle cx="10" cy="8" r="3" />
          <path d="M4 19c.8-3 3.2-4.5 6-4.5 1.2 0 2.3.3 3.3.9M15.5 17.5l2 2 3.5-4" />
        </svg>
      );
    case "analytics":
      return (
        <svg {...common}>
          <path d="M4 19V5M4 19h16" />
          <path d="M8 16v-4M12 16V8M16 16v-6" />
        </svg>
      );
    case "waba":
      return (
        <svg {...common}>
          <path d="M21 12a9 9 0 1 1-16.6 4.6L3 21l4.5-1.3A9 9 0 0 1 21 12Z" />
          <path d="M8.5 10.5c.5 2.5 2.5 4.5 5 5l1.5-1.5 2.5 1c-.3 1.5-1.5 2.5-3 2.5-4.5 0-8.5-4-8.5-8.5 0-1.5 1-2.7 2.5-3l1 2.5-1.5 1.5Z" />
        </svg>
      );
    case "wallet":
      return (
        <svg {...common}>
          <rect x="3" y="6" width="18" height="13" rx="2" />
          <path d="M3 10h18M16 15h.01" />
        </svg>
      );
    case "payments":
      return (
        <svg {...common}>
          <rect x="3" y="6" width="18" height="12" rx="2" />
          <path d="M3 10h18M7 15h4" />
        </svg>
      );
    case "widget":
      return (
        <svg {...common}>
          <circle cx="12" cy="12" r="9" />
          <path d="M3 12h18M12 3c2.5 2.6 3.8 5.7 3.8 9S14.5 18.4 12 21c-2.5-2.6-3.8-5.7-3.8-9S9.5 5.6 12 3z" />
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
    case "routing":
      return (
        <svg {...common}>
          <circle cx="12" cy="12" r="2" />
          <path d="M4 6h4l2 3-2 3H4" />
          <path d="M20 6h-4l-2 3 2 3h4" />
          <path d="M4 18h6" />
          <path d="M14 18h6" />
          <circle cx="10" cy="18" r="1.5" />
          <circle cx="14" cy="18" r="1.5" />
        </svg>
      );
    case "models":
      return (
        <svg {...common}>
          <rect x="4" y="5" width="16" height="14" rx="2" />
          <path d="M8 9h8M8 12h8M8 15h5" />
        </svg>
      );
    case "support":
      return (
        <svg {...common}>
          <circle cx="12" cy="12" r="9" />
          <path d="M9.5 9.3A2.6 2.6 0 1 1 12 12.5V14" />
          <path d="M12 17.5h.01" />
        </svg>
      );
    case "integrations":
      return (
        <svg {...common}>
          <circle cx="6" cy="6" r="2.5" />
          <circle cx="18" cy="6" r="2.5" />
          <circle cx="12" cy="18" r="2.5" />
          <path d="M8 7.5 10.5 16M16 7.5 13.5 16M8.5 6h7" />
        </svg>
      );
    case "telemetry":
      return (
        <svg {...common}>
          <path d="M4 19V5M4 19h16" />
          <path d="M8 15v-3M12 15V7M16 15v-5" />
          <path d="M19 4l1 2 2 .3-1.5 1.4.4 2.1L19 8.7l-1.9 1.1.4-2.1L16 6.3l2-.3z" />
        </svg>
      );
    default:
      return (
        <svg {...common}>
          <circle cx="12" cy="12" r="8" />
          <path d="M12 8v.01M12 12v4" />
        </svg>
      );
  }
}

function MarketingGlyph() {
  return (
    <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M3 11v3l4 .5V10.5L3 11z" />
      <path d="M7 10.5 18 5v13l-11-3.5" />
      <path d="M9 15v3.5a1.5 1.5 0 0 0 3 0V16" />
      <path d="M20.5 9a4 4 0 0 1 0 5" />
    </svg>
  );
}

function SidebarToggleIcon({ direction }: { direction: "expand" | "collapse" }) {
  return (
    <svg className="h-4 w-4 shrink-0" viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <rect x="3.5" y="4" width="17" height="16" rx="2" stroke="currentColor" strokeWidth="1.6" />
      <path d="M9 4.8v14.4" stroke="currentColor" strokeWidth="1.6" />
      {direction === "expand" ? (
        <path d="M12.2 9.2v5.6l4.2-2.8-4.2-2.8z" fill="currentColor" />
      ) : (
        <path d="M6.8 12 4.6 10.6v2.8L6.8 12z" fill="currentColor" />
      )}
    </svg>
  );
}

function applyAntcoreTab() {
  document.title = "Antcore";
}

function AccountChevron({ className }: { className?: string }) {
  return (
    <svg className={className || "h-3.5 w-3.5 shrink-0"} viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <path d="M9 6l6 6-6 6" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function AccountMark({ open, src }: { open: boolean; src: string }) {
  if (src) {
    const wordmark = src === "/antcore-wordmark.webp";
    const box = open
      ? "max-h-14 max-w-full object-contain object-left"
      : (wordmark ? "h-6 w-10 object-contain" : "h-8 w-8 object-contain");
    return <img src={src} alt="" className={box} />;
  }
  return (
    <span
      aria-hidden="true"
      className={(open ? "block h-12 w-full" : "block h-8 w-8") + " rounded border border-dashed border-slate-500 group-hover:border-teal-300 group-focus-visible:border-teal-300"}
    />
  );
}

function AccountButton({
  open,
  src,
  name,
  label,
  current,
  onOpen
}: {
  open: boolean;
  src: string;
  name: string;
  label: string;
  current: boolean;
  onOpen: () => void;
}) {
  const shown = name || "—";
  const focus = " focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-teal-300";
  if (!open) {
    return (
      <button
        type="button"
        className={
          "group mb-2 flex w-full flex-col items-center rounded border px-0.5 py-1 text-center transition-colors hover:border-slate-600 hover:bg-slate-800 " +
          (current ? "border-teal-500 bg-slate-800 text-white" : "border-transparent text-slate-200") +
          focus
        }
        aria-current={current ? "page" : undefined}
        title={label + " · " + shown}
        onClick={onOpen}
      >
        <AccountMark open={false} src={src} />
        <span className="mt-1 inline-flex max-w-full items-center justify-center gap-0.5 text-[10px] font-semibold leading-none text-teal-200">
          {label}
          <AccountChevron className="h-2.5 w-2.5 shrink-0" />
        </span>
        <span className="mt-0.5 line-clamp-2 w-full break-all text-[9px] leading-tight text-slate-300">{shown}</span>
      </button>
    );
  }
  return (
    <button
      type="button"
      className={
        "group mb-3 flex w-full flex-col rounded-xl border bg-[#0c1220] p-3 text-left transition-colors hover:border-teal-400 hover:bg-slate-900 " +
        (current ? "border-teal-400" : "border-slate-700") +
        focus
      }
      aria-current={current ? "page" : undefined}
      title={label + " · " + shown}
      onClick={onOpen}
    >
      <AccountMark open src={src} />
      <span className="mt-2 flex items-center justify-between gap-2 text-xs font-semibold text-teal-200">
        <span>{label}</span>
        <AccountChevron />
      </span>
      <span className="mt-1 break-all text-xs leading-snug text-slate-100">{shown}</span>
    </button>
  );
}

function SignedInBox({
  t,
  colony,
  tokenLabel,
  onColony,
  onLeave
}: {
  t: Record<string, string>;
  colony: string;
  tokenLabel: string;
  onColony: () => void;
  onLeave: () => void;
}) {
  return (
    <div className="rounded-xl border border-slate-800 bg-[#0c1220] p-3">
      <button
        type="button"
        className={"inline-flex max-w-full truncate rounded-full bg-teal-600 px-2.5 py-0.5 text-left text-[11px] font-medium text-white " + hoverTealChip}
        onClick={onColony}
      >
        {colony} · {tokenLabel}
      </button>
      <button
        type="button"
        className="mt-3 w-full rounded-lg border border-slate-800 bg-[#070b14] px-3 py-2 text-center text-sm text-slate-100 transition-colors hover:bg-slate-900"
        onClick={onLeave}
      >
        {t.logout}
      </button>
    </div>
  );
}

function storedRoles(): string[] {
  try {
    const raw = sessionStorage.getItem("roles");
    const parsed = raw ? JSON.parse(raw) : null;
    if (Array.isArray(parsed)) return parsed.filter((item) => typeof item === "string");
  } catch {
    /* a bad saved list leaves the role blank */
  }
  return [];
}

function canChangePhoto(roles: string[]) {
  return roles.indexOf("owner") >= 0 || roles.indexOf("admin") >= 0;
}

function langButtonClass(code: Lang, current: Lang) {
  const on = code === current;
  if (code === "en") {
    return on
      ? "rounded bg-sky-500 px-2 py-1 text-xs font-semibold text-white"
      : "rounded border border-sky-900 bg-slate-900 px-2 py-1 text-xs text-sky-300 hover:bg-sky-950";
  }
  if (code === "ms") {
    return on
      ? "rounded bg-emerald-400 px-2 py-1 text-xs font-semibold text-slate-950"
      : "rounded border border-emerald-900 bg-slate-900 px-2 py-1 text-xs text-emerald-300 hover:bg-emerald-950";
  }
  return on
    ? "rounded bg-amber-400 px-2 py-1 text-xs font-semibold text-slate-950"
    : "rounded border border-amber-900 bg-slate-900 px-2 py-1 text-xs text-amber-200 hover:bg-amber-950";
}

function LanguageSwitch({ lang, setLang, stacked }: { lang: Lang; setLang: (next: Lang) => void; stacked?: boolean }) {
  const items: { id: Lang; label: string; name: string }[] = [
    { id: "en", label: "EN", name: "English" },
    { id: "ms", label: "BM", name: "Bahasa Melayu" },
    { id: "zh", label: "ZH", name: "中文" }
  ];
  return (
    <div className={stacked ? "mt-4 flex flex-col gap-1" : "mt-6 flex gap-2"} role="group" aria-label="Language">
      {items.map((item) => (
        <button
          key={item.id}
          type="button"
          className={langButtonClass(item.id, lang)}
          aria-pressed={lang === item.id}
          title={item.name}
          onClick={() => setLang(item.id)}
        >
          {item.label}
        </button>
      ))}
    </div>
  );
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

function storedPage(): Page {
  // Stripe Checkout return (/payments?paid=… or ?cancelled=…) opens Payments.
  try {
    const params = new URLSearchParams(window.location.search);
    if (params.get("marketPaid") || params.get("marketCancelled")) {
      return "market";
    }
    if (window.location.pathname.indexOf("payments") >= 0 && (params.get("paid") || params.get("cancelled") || params.get("mockPayment"))) {
      return "payments";
    }
  } catch { /* fall through */ }
  try {
    const linked = new URLSearchParams(window.location.search).get("page");
    if (linked && nav.some((item) => item.id === linked)) return linked as Page;
  } catch { /* fall through */ }
  try {
    const remembered = localStorage.getItem("antcore:page");
    if (remembered && nav.some((item) => item.id === remembered)) return remembered as Page;
  } catch { /* fall through */ }
  const raw = sessionStorage.getItem("page");
  if (raw && nav.some((item) => item.id === raw)) return raw as Page;
  return "dashboard";
}

export default function App() {
  const [lang, setLang] = useState<Lang>("en");
  const [company, setCompany] = useState(sessionStorage.getItem("token") ? (sessionStorage.getItem("company") || "") : "");
  const [companyName, setCompanyName] = useState(sessionStorage.getItem("companyName") || "");
  const [pwaBadges, setPwaBadges] = useState<{ handover: number; pendingBookings: number; total: number }>(
    { handover: 0, pendingBookings: 0, total: 0 });
  const [setupState, setSetupState] = useState<any>(null);
  useEffect(() => {
    if (!company) { setPwaBadges({ handover: 0, pendingBookings: 0, total: 0 }); setAppBadge(0); return; }
    let live = true;
    const loadBadges = () => {
      api("/api/pwa/" + company + "/badges")
        .then((d: any) => {
          if (!live) return;
          const next = {
            handover: Number(d.handover || 0),
            pendingBookings: Number(d.pendingBookings || 0),
            total: Number(d.total || 0)
          };
          setPwaBadges(next);
          setAppBadge(next.total);
        })
        .catch(() => { /* badges are decoration; keep last known counts */ });
    };
    loadBadges();
    const timer = window.setInterval(loadBadges, 30000);
    return () => { live = false; window.clearInterval(timer); };
  }, [company]);
  const [industry, setIndustry] = useState(sessionStorage.getItem("industry") || "");
  const [logo, setLogo] = useState(sessionStorage.getItem("logo") || "");
  const [logoCustom, setLogoCustom] = useState(() => sessionStorage.getItem("logoCustom") === "1");
  const [email, setEmail] = useState(sessionStorage.getItem("email") || "");
  const [displayName, setDisplayName] = useState(sessionStorage.getItem("displayName") || "");
  const [username, setUsername] = useState(sessionStorage.getItem("username") || "");
  const [contactPhone, setContactPhone] = useState(sessionStorage.getItem("contactPhone") || "");
  const [roles, setRoles] = useState<string[]>(storedRoles);
  const [tokenLabel, setTokenLabel] = useState(sessionStorage.getItem("tokenLabel") || "platform_tokens");
  const [pages, setPages] = useState<Page[]>(storedPages);
  const [colony, setColony] = useState(() => colonyCode(sessionStorage.getItem("colony"), sessionStorage.getItem("company")));
  const [colonyOpen, setColonyOpen] = useState("");
  const [page, setPage] = useState<Page>(storedPage);
  const [crmTab, setCrmTab] = useRememberedTab("crmTab", "requests", ["requests", "integration"] as const);
  const [crmInitialSource, setCrmInitialSource] = useState("");
  const [accountOpen, setAccountOpenState] = useState(() => {
    try { return localStorage.getItem("antcore:accountOpen") === "1"; } catch { return false; }
  });
  function setAccountOpen(open: boolean) {
    setAccountOpenState(open);
    try {
      if (open) localStorage.setItem("antcore:accountOpen", "1");
      else localStorage.removeItem("antcore:accountOpen");
    } catch { /* private mode */ }
  }
  const [subscriptionExpired, setSubscriptionExpired] = useState(() => sessionStorage.getItem("subscriptionExpired") === "1");
  const [navOpen, setNavOpen] = useState(() => window.matchMedia("(min-width: 768px)").matches);
  const [mobileViewport, setMobileViewport] = useState(() => currentMobileViewport());
  useEffect(() => {
    const sync = () => setMobileViewport(currentMobileViewport());
    window.addEventListener("resize", sync);
    const mq = window.matchMedia("(display-mode: standalone)");
    if (mq.addEventListener) mq.addEventListener("change", sync);
    sync();
    return () => {
      window.removeEventListener("resize", sync);
      if (mq.removeEventListener) mq.removeEventListener("change", sync);
    };
  }, []);
  const [marketingOpen, setMarketingOpen] = useState<boolean>(() => {
    try {
      return initialMarketingOpen(localStorage.getItem(MARKETING_OPEN_STORAGE_KEY), storedPage());
    } catch {
      return initialMarketingOpen(null, storedPage());
    }
  });

  function setMarketingOpenRemembered(open: boolean) {
    setMarketingOpen(open);
    try {
      localStorage.setItem(MARKETING_OPEN_STORAGE_KEY, open ? "1" : "0");
    } catch {
      /* private mode: state still works for this session */
    }
  }

  // Active item inside Marketing auto-expands the group (manual collapse
  // afterwards still works until the next navigation into the group).
  useEffect(() => {
    if (isMarketingPage(page)) setMarketingOpenRemembered(true);
  }, [page]);
  const t = copy[lang];

  function choosePage(id: Page) {
    if (id === "mobile" && !currentMobileViewport()) id = "dashboard";
    // Tabs synced PWA/browser: phone/PWA opens every tab; only the
    // Mobile tab is desktop-hidden (guard above).
    setAccountOpen(false);
    setCrmInitialSource("");
    setPage(id);
    sessionStorage.setItem("page", id);
    if (window.innerWidth < 768) setNavOpen(false);
  }

  // In-app links like ?page=dashboard#platform-connections / ?page=ads /
  // ?page=billing: page state lives in React, not the URL, so when the href
  // matches the current URL the browser only changes the hash and nothing
  // happens (Manage ads "Connect Facebook" no-response). Intercept and
  // navigate in-app instead; modified clicks keep normal browser behaviour.
  useEffect(() => {
    function onClick(event: MouseEvent) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const target = event.target;
      if (!(target instanceof Element)) return;
      const link = target.closest('a[href^="?page="]');
      if (!(link instanceof HTMLAnchorElement)) return;
      const url = new URL(link.href, window.location.href);
      const id = url.searchParams.get("page");
      if (!id || !nav.some((item) => item.id === id)) return;
      event.preventDefault();
      window.history.pushState({}, "", window.location.pathname + url.search + url.hash);
      choosePage(id as Page);
    }
    document.addEventListener("click", onClick);
    return () => document.removeEventListener("click", onClick);
  });

  function openAccount() {
    setAccountOpen(true);
    if (window.innerWidth < 768) setNavOpen(false);
  }

  const siteSuperuser = isSiteSuperuser(roles, email, username);

  // Setup wizard leaves the sidebar at 100% / go-live done. Refetch when the
  // company changes and whenever the user navigates (e.g. finishing go-live),
  // so completion hides it without a reload. Route itself stays accessible.
  useEffect(() => {
    if (!company || siteSuperuser) { setSetupState(null); return; }
    let live = true;
    api("/api/onboarding/" + company)
      .then((body: any) => { if (live) setSetupState(body); })
      .catch(() => { if (live) setSetupState(null); });
    return () => { live = false; };
  }, [company, page, siteSuperuser]);
  const setupComplete = isSetupComplete(setupState);

  useEffect(() => {
    function syncSubscription() {
      setSubscriptionExpired(sessionStorage.getItem("subscriptionExpired") === "1");
    }
    window.addEventListener("funnelai-subscription", syncSubscription);
    return () => window.removeEventListener("funnelai-subscription", syncSubscription);
  }, []);

  useEffect(() => {
    sessionStorage.setItem("page", page);
    try { localStorage.setItem("antcore:page", page); } catch { /* private mode */ }
    try {
      if (window.location.pathname.indexOf("/expert") !== 0) {
        const params = new URLSearchParams(window.location.search);
        if (params.get("page") !== page) {
          params.set("page", page);
          window.history.replaceState({}, "", window.location.pathname + "?" + params.toString() + window.location.hash);
        }
      }
    } catch { /* non-browser */ }
  }, [page]);

  // Back/forward or a pasted ?page= deep link moves the app too.
  useEffect(() => {
    const onPop = () => {
      try {
        const linked = new URLSearchParams(window.location.search).get("page");
        if (linked && nav.some((item) => item.id === linked)) setPage(linked as Page);
      } catch { /* ignore */ }
    };
    window.addEventListener("popstate", onPop);
    return () => window.removeEventListener("popstate", onPop);
  }, []);

  useEffect(() => {
    if (siteSuperuser) {
      if (!isSuperuserPage(page)) setPage("users");
      return;
    }
    if (page === "telemetry" || page === "models") {
      setPage(pages.length > 0 ? pages[0] : "dashboard");
      return;
    }
    if (page === "mobile" && !mobileViewport) {
      setPage("dashboard");
      return;
    }
    if (!canOpenOutsideServerPages(page, canChangePhoto(roles)) && pages.length > 0 && pages.indexOf(page) < 0) {
      setPage(pages[0]);
    }
  }, [pages, page, siteSuperuser, mobileViewport, roles]);

  function leave() {
    sessionStorage.removeItem("company");
    sessionStorage.removeItem("companyName");
    sessionStorage.removeItem("industry");
    sessionStorage.removeItem("token");
    window.dispatchEvent(new Event("antcore-session"));
    sessionStorage.removeItem("logo");
    sessionStorage.removeItem("logoCustom");
    sessionStorage.removeItem("email");
    sessionStorage.removeItem("displayName");
    sessionStorage.removeItem("username");
    sessionStorage.removeItem("contactPhone");
    sessionStorage.removeItem("roles");
    sessionStorage.removeItem("tokenLabel");
    sessionStorage.removeItem("pages");
    sessionStorage.removeItem("tier");
    sessionStorage.removeItem("colony");
    sessionStorage.removeItem("subscriptionExpired");
    sessionStorage.removeItem("page");
    try { localStorage.removeItem("antcore:page"); localStorage.removeItem("antcore:accountOpen"); } catch { /* ignore */ }
    setSubscriptionExpired(false);
    setCompany("");
    setColony("sprout");
    setColonyOpen("");
    setAccountOpen(false);
    setCompanyName("");
    setLogo("");
    setLogoCustom(false);
    setEmail("");
    setDisplayName("");
    setUsername("");
    setContactPhone("");
    setRoles([]);
    setTokenLabel("platform_tokens");
    setPages(nav.map((item) => item.id));
    if (siteSuperuser) setPage("dashboard");
  }

  const companyAdmin = canChangePhoto(roles);
  const visibleNav = siteSuperuser
    ? nav.filter((item) => isSuperuserPage(item.id))
    : nav.filter((item) => item.id !== "telemetry" && item.id !== "models" && item.id !== "expertApprovals"
        && isTabVisibleOnFormFactor(item.id, mobileViewport)
        && (item.id === "mobile" || item.id === "support" || item.id === "wallet" || item.id === "waba" || item.id === "branches" || item.id === "ads" || pages.indexOf(item.id) >= 0)
        && !(item.id === "market" && !companyAdmin)
        && !(item.id === "wallet" && !companyAdmin)
        && !(item.id === "waba" && !companyAdmin)
        && !(item.id === "ads" && !companyAdmin)
        && !(item.id === "onboarding" && setupComplete));
  const screen: Page = siteSuperuser
    ? (isSuperuserPage(page) ? page : "users")
    : ((page === "market" && !companyAdmin) || (page === "wallet" && !companyAdmin) || (page === "waba" && !companyAdmin) || (page === "ads" && !companyAdmin) || page === "expertApprovals"
        || (page === "mobile" && !mobileViewport) ? "dashboard" : page);
  const mark = logo || "";
  const antcoreHome = company.trim().toLowerCase() === "antcore";
  // The Antcore tenant keeps an empty photo until someone uploads one.
  // A website superuser already owns the software, so their account photo is the existing wordmark.
  const bottomLogo = antcoreHome && !logoCustom
    ? (siteSuperuser ? "/antcore-wordmark.webp" : "")
    : mark;
  const signedInName = displayName.trim() || email.trim() || username.trim();

  function showLogo(code: string, next: string) {
    if (code.trim().toLowerCase() !== company.trim().toLowerCase()) return;
    sessionStorage.setItem("logo", next);
    sessionStorage.setItem("logoCustom", "1");
    setLogo(next);
    setLogoCustom(true);
  }

  useEffect(() => {
    applyAntcoreTab();
  }, []);

  useEffect(() => {
    if (!colonyOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") setColonyOpen("");
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [colonyOpen]);

  useEffect(() => {
    if (!accountOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") setAccountOpen(false);
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [accountOpen]);

  useEffect(() => {
    if (!company) return;
    const sessionId = new URLSearchParams(window.location.search).get("session_id");
    if (!sessionId) return;
    let stopped = false;
    api("/api/billing/confirm?session_id=" + encodeURIComponent(sessionId))
      .then((body) => {
        if (stopped) return;
        const next = colonyFromCheckout(body);
        if (next) {
          sessionStorage.setItem("colony", next);
          setColony(next);
        }
        window.history.replaceState({}, "", window.location.pathname);
      })
      .catch(() => { /* a failed return leaves the address so it can be tried again */ });
    return () => { stopped = true; };
  }, [company]);

  useEffect(() => {
    if (!company) return;
    let lastTouch = 0;
    let stopped = false;
    function currentIdle() {
      if (siteSuperuser) return 0;
      const raw = sessionStorage.getItem("idleMinutes");
      const next = Number(raw);
      if (raw == null || raw === "" || !Number.isFinite(next)) return 10;
      return next < 5 ? 5 : next;
    }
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
      if (stopped) return;
      const limit = currentIdle();
      if (limit <= 0) return;
      const last = Number(sessionStorage.getItem("lastActivity") || Date.now());
      if (Date.now() - last >= limit * 60 * 1000) kick();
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
        if (Number.isFinite(next) && next >= 5) {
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
          if (Number.isFinite(next) && next >= 5) {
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
          if (typeof body.email === "string") {
            sessionStorage.setItem("email", body.email);
            setEmail(body.email);
          }
          if (typeof body.contactPhone === "string") {
            sessionStorage.setItem("contactPhone", body.contactPhone);
            setContactPhone(body.contactPhone);
          }
          if (typeof body.tokenLabel === "string" && body.tokenLabel) {
            sessionStorage.setItem("tokenLabel", body.tokenLabel);
            setTokenLabel(body.tokenLabel);
          }
          if (typeof body.displayName === "string") {
            sessionStorage.setItem("displayName", body.displayName);
            setDisplayName(body.displayName);
          }
          if (typeof body.username === "string") {
            sessionStorage.setItem("username", body.username);
            setUsername(body.username);
          }
          if (Array.isArray(body.roles)) {
            const nextRoles = body.roles.filter((item: unknown) => typeof item === "string");
            sessionStorage.setItem("roles", JSON.stringify(nextRoles));
            setRoles(nextRoles);
          }
          if (typeof body.companyName === "string" && body.companyName) {
            sessionStorage.setItem("companyName", body.companyName);
            setCompanyName(body.companyName);
          }
          if (typeof body.industry === "string") {
            sessionStorage.setItem("industry", body.industry);
            setIndustry(body.industry);
          }
          if (typeof body.logo === "string") {
            if (body.logo) {
              sessionStorage.setItem("logo", body.logo);
              sessionStorage.setItem("logoCustom", "1");
              setLogo(body.logo);
              setLogoCustom(true);
            } else {
              sessionStorage.removeItem("logo");
              sessionStorage.removeItem("logoCustom");
              setLogo("");
              setLogoCustom(false);
            }
          }
          const expired = body.subscriptionExpired === true;
          sessionStorage.setItem("subscriptionExpired", expired ? "1" : "0");
          setSubscriptionExpired(expired);
        })
        .catch(() => { /* keep the stored limit */ });
    }
    return () => {
      stopped = true;
      window.clearInterval(timer);
      events.forEach((name) => window.removeEventListener(name, bump));
      window.removeEventListener("funnelai-session-end", onEnd);
    };
  }, [company, siteSuperuser]);

  if (typeof window !== "undefined" && window.location.pathname.indexOf("/expert") === 0) {
    return <ExpertPortal lang={lang} setLang={setLang} />;
  }
  const resetOpen = typeof window !== "undefined" && !!new URLSearchParams(window.location.search).get("reset");
  if (!company || resetOpen) {
    return (
      <Login
        t={t}
        lang={lang}
        setLang={setLang}
        onIn={(code, name, nextLogo, nextPages) => {
          setCompany(code);
          setCompanyName(name);
          setLogo(nextLogo);
          setLogoCustom(sessionStorage.getItem("logoCustom") === "1");
          setPages(nextPages);
          setEmail(sessionStorage.getItem("email") || "");
          setDisplayName(sessionStorage.getItem("displayName") || "");
          setUsername(sessionStorage.getItem("username") || "");
          setContactPhone(sessionStorage.getItem("contactPhone") || "");
          setRoles(storedRoles());
          setTokenLabel(sessionStorage.getItem("tokenLabel") || "platform_tokens");
          setColony(colonyCode(sessionStorage.getItem("colony"), code));
          setIndustry(sessionStorage.getItem("industry") || "");
          setSubscriptionExpired(sessionStorage.getItem("subscriptionExpired") === "1");
        }}
      />
    );
  }

  const itemClass = (id: Page, collapsed: boolean, indent?: boolean) =>
    `mb-1 rounded-xl text-sm ${collapsed ? "flex w-10 flex-col items-center justify-center py-2" : indent ? "ml-3 flex w-[calc(100%-0.75rem)] items-center gap-2 px-2.5 py-2.5 text-left" : "flex w-full items-center gap-2.5 px-3 py-2.5 text-left"} ${
      screen === id
        ? `bg-[linear-gradient(90deg,rgba(216,180,106,.22),rgba(216,180,106,.06))] font-semibold text-[#f1dba4] shadow-[inset_2px_0_0_#d8b46a] ${hoverActive}`
        : `text-slate-300 ${hoverSlate}`
    }`;

  const marketingActive = isMarketingPage(screen);
  const navEntries = groupNavItems(visibleNav);

  function navBadge(id: Page): number {
    if (id === "mobile") return pwaBadges.total;
    // Chatbot badge = real unresolved handovers only (same count as the
    // Mobile handover list and Dashboard open handovers). Learning-review
    // pending has its own Review badge inside Chatbot, not here.
    if (id === "child") return pwaBadges.handover;
    if (id === "calendar") return pwaBadges.pendingBookings;
    return 0;
  }

  function navBadgeLabel(id: Page): string {
    if (id === "child") return t.handoverBadge + ": " + navBadge(id);
    if (id === "calendar") return t.pendingBookingsBadge + ": " + navBadge(id);
    if (id === "mobile") return t.handoverBadge + " + " + t.pendingBookingsBadge + ": " + navBadge(id);
    return String(navBadge(id));
  }

  function renderNavItem(item: NavItem, collapsed: boolean, indent?: boolean) {
    if (collapsed) {
      return (
        <button
          key={item.id}
          type="button"
          className={itemClass(item.id, true)}
          aria-label={item.soon ? t[item.key] + " " + t.soon : t[item.key]}
          title={item.soon ? t[item.key] + " · " + t.soon : t[item.key]}
          onClick={() => choosePage(item.id)}
        >
          <NavGlyph id={item.id} />
          {navBadge(item.id) > 0 && (
            <span className="rounded-full bg-gold-grad px-1.5 text-[9px] font-bold leading-tight text-[#1a1206]" title={navBadgeLabel(item.id)} aria-label={navBadgeLabel(item.id)}>{badgeLabel(navBadge(item.id))}</span>
          )}
          {item.soon && <span className="text-[9px] font-semibold leading-none text-amber-200">{t.soon}</span>}
        </button>
      );
    }
    const label = t[item.key];
    return (
      <button key={item.id} type="button" className={itemClass(item.id, false, indent)} title={t[item.key]} onClick={() => choosePage(item.id)}>
        <span className="inline-flex h-5 w-5 shrink-0 items-center justify-center">
          <NavGlyph id={item.id} />
        </span>
        <span className="min-w-0 flex-1 truncate whitespace-nowrap">{label}</span>
        {navBadge(item.id) > 0 && (
          <span className="ml-auto shrink-0 rounded-full bg-gold-grad px-2 py-0.5 text-xs font-bold text-[#1a1206]" title={navBadgeLabel(item.id)} aria-label={navBadgeLabel(item.id)}>
            {badgeLabel(navBadge(item.id))}
          </span>
        )}
        {item.soon && <span className="ml-auto shrink-0 text-xs font-semibold text-amber-200">{t.soon}</span>}
        {!item.soon && !item.r1 && <span className="ml-auto shrink-0 text-xs text-amber-300">{t.later}</span>}
      </button>
    );
  }

  function renderMarketingGroup(items: NavItem[], collapsed: boolean) {
    const anySoon = items.some((item) => item.soon);
    if (collapsed) {
      // Icon rail: one Marketing button instead of three; opens the sidebar
      // with the group expanded.
      return (
        <button
          key="marketing"
          type="button"
          className={`mb-1 flex w-10 flex-col items-center justify-center rounded-xl py-2 text-sm ${
            marketingActive
              ? `bg-[linear-gradient(90deg,rgba(216,180,106,.22),rgba(216,180,106,.06))] font-semibold text-[#f1dba4] shadow-[inset_2px_0_0_#d8b46a] ${hoverActive}`
              : `text-slate-300 ${hoverSlate}`
          }`}
          aria-label={t.groupMarketing || "Marketing"}
          title={t.groupMarketing || "Marketing"}
          aria-expanded={marketingOpen}
          onClick={() => { setMarketingOpenRemembered(true); setNavOpen(true); }}
        >
          <MarketingGlyph />
          {anySoon && <span className="text-[9px] font-semibold leading-none text-amber-200">{t.soon}</span>}
        </button>
      );
    }
    return (
      <div key="marketing">
        <button
          type="button"
          className={`mb-1 flex w-full items-center gap-2.5 rounded-xl px-3 py-2.5 text-left text-sm ${
            marketingActive && !marketingOpen
              ? `bg-[linear-gradient(90deg,rgba(216,180,106,.22),rgba(216,180,106,.06))] font-semibold text-[#f1dba4] shadow-[inset_2px_0_0_#d8b46a] ${hoverActive}`
              : `text-slate-300 ${hoverSlate}`
          }`}
          aria-expanded={marketingOpen}
          onClick={() => setMarketingOpenRemembered(!marketingOpen)}
        >
          <span className="inline-flex shrink-0">
            <MarketingGlyph />
          </span>
          <span className="min-w-0 flex-1 truncate whitespace-nowrap">{t.groupMarketing || "Marketing"}</span>
          {!marketingOpen && anySoon && (
            <span className="ml-auto shrink-0 text-xs font-semibold text-amber-200">{t.soon}</span>
          )}
          <span
            aria-hidden="true"
            className={`${!marketingOpen && anySoon ? "" : "ml-auto "}shrink-0 text-slate-400 transition-transform duration-200 ${marketingOpen ? "rotate-90" : ""}`}
          >
            <AccountChevron />
          </span>
        </button>
        {marketingOpen && items.map((item) => renderNavItem(item, false, true))}
      </div>
    );
  }

  return (
    <div className="flex h-screen overflow-hidden pt-[env(safe-area-inset-top,0px)] pb-[env(safe-area-inset-bottom,0px)]">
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
            ? "fixed inset-y-0 left-0 z-40 flex h-screen w-64 shrink-0 flex-col overflow-hidden border-r border-[rgba(216,180,106,.18)] bg-[linear-gradient(180deg,#0b1426_0%,#060b16_100%)] p-4 pt-[calc(1rem+env(safe-area-inset-top,0px))] pb-[calc(1rem+env(safe-area-inset-bottom,0px))] md:static md:z-auto md:pt-4 md:pb-4"
            : "sticky top-0 z-20 flex h-screen w-14 shrink-0 flex-col items-center self-start overflow-hidden border-r border-[rgba(216,180,106,.18)] bg-[linear-gradient(180deg,#0b1426_0%,#060b16_100%)] py-3"
        }
      >
        {navOpen ? (
          <>
            <div className="mb-3 shrink-0">
              <button type="button" className="rounded" onClick={openAccount}>
                <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="h-8 max-w-[9.5rem] object-contain object-left" />
              </button>
              <button
                type="button"
                className={"mt-3 flex w-full items-center gap-2 rounded-lg border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-200 " + hoverSlate}
                aria-expanded={true}
                aria-label={t.collapse}
                onClick={() => setNavOpen(false)}
              >
                <SidebarToggleIcon direction="collapse" />
                <span>{t.collapse}</span>
              </button>
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto">
              {navEntries.map((entry) => entry.type === "group"
                ? renderMarketingGroup(entry.items, false)
                : renderNavItem(entry.item, false))}
            </div>
            <div className="mt-3 shrink-0">
              <AccountButton
                open
                src={bottomLogo}
                name={signedInName}
                label={t.account}
                current={accountOpen}
                onOpen={openAccount}
              />
              <SignedInBox
                t={t}
                colony={colony}
                tokenLabel={tokenLabel}
                onColony={() => setColonyOpen(colony)}
                onLeave={leave}
              />
              <LanguageSwitch lang={lang} setLang={setLang} />
            </div>
          </>
        ) : (
          <>
            <button type="button" className="mb-2 rounded" onClick={openAccount}>
              <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="h-6 w-10 object-contain object-left" />
            </button>
            <button
              type="button"
              className={"mb-3 flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border border-slate-700 bg-[#121826] text-slate-200 " + hoverSlate}
              aria-expanded={false}
              aria-label={t.expand}
              title={t.expand}
              onClick={() => setNavOpen(true)}
            >
              <SidebarToggleIcon direction="expand" />
            </button>
            <div className="flex min-h-0 w-full flex-1 flex-col items-center overflow-y-auto">
              {navEntries.map((entry) => entry.type === "group"
                ? renderMarketingGroup(entry.items, true)
                : renderNavItem(entry.item, true))}
            </div>
            <div className="mt-3 flex w-full shrink-0 flex-col items-center border-t border-slate-800 pt-2">
              <AccountButton
                open={false}
                src={bottomLogo}
                name={signedInName}
                label={t.account}
                current={accountOpen}
                onOpen={openAccount}
              />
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
              <LanguageSwitch lang={lang} setLang={setLang} stacked />
            </div>
          </>
        )}
      </aside>
      <main
        className={
          "min-h-0 min-w-0 flex-1 p-4 md:p-6 "
          + (screen === "telemetry" || screen === "models"
            ? "flex flex-col overflow-hidden"
            : "overflow-y-auto")
        }
      >
        {screen === "dashboard" && <Dashboard company={company} t={t} onNavigate={(target, waUser) => { if (target === "chat" && waUser) { sessionStorage.setItem("chatbotSession:" + company, waUser); sessionStorage.setItem("chatbotPanel", "conversation"); setPage("child"); } else if (target === "crm") { setCrmTab("requests"); setCrmInitialSource(""); setPage("crm"); } else setPage(target as Page); }} onOpenBookingRequests={() => { setCrmTab("requests"); setCrmInitialSource(""); setPage("crm"); }} onOpenFacebookLeads={() => { setCrmTab("requests"); setCrmInitialSource("facebook"); setPage("crm"); }} />}
        {screen === "mobile" && <MobilePage company={company} lang={lang} onNavigate={(target) => choosePage(target)} />}
        {screen === "onboarding" && <OnboardingPage company={company} lang={lang} t={t} onNavigate={(target) => setPage(target as Page)} />}
        {screen === "engine" && <EngineHub company={company} t={t} />}
        {screen === "funnel" && <FunnelBuilder company={company} t={t} lang={lang} onOpenSession={(leadKey) => { sessionStorage.setItem("chatbotSession:" + company, leadKey); sessionStorage.setItem("chatbotPanel", "conversation"); setPage("child"); }} />}
        {screen === "social" && <Social company={company} t={t} lang={lang} />}
        {screen === "child" && <Child company={company} colony={colony} displayName={displayName} t={t} lang={lang} canDeleteContact={companyAdmin || siteSuperuser} />}
        {screen === "crm" && <Crm key={crmInitialSource} company={company} t={t} lang={lang} initialTab={crmTab} initialSource={crmInitialSource} tab={crmTab} onTabChange={setCrmTab} />}
        {screen === "intake" && <Intake company={company} t={t} />}
        {screen === "knowledge" && <Knowledge company={company} t={t} />}
        {screen === "promoSchedule" && <PromoSchedulePage company={company} t={t} lang={lang} onCreateCampaign={(promoId) => { sessionStorage.setItem("campaignPromoId", String(promoId)); setPage("campaigns"); }} />}
        {screen === "campaigns" && <CampaignsPage company={company} lang={lang} />}
        {screen === "ads" && <AdsPage company={company} t={t} onNavigate={(target) => choosePage(target as Page)} />}
        {screen === "calendar" && <CalendarPage company={company} t={t} />}
        {screen === "catalog" && <CatalogPage company={company} lang={lang} onNavigate={(target) => setPage(target as Page)} />}
        {screen === "branches" && <BranchesPage company={company} lang={lang} onNavigate={(target) => setPage(target as Page)} />}
        {(screen === "market" && companyAdmin && !siteSuperuser) && <Marketplace company={company} lang={lang} />}
        {(screen === "expertApprovals" && siteSuperuser) && <ExpertApprovals lang={lang} />}
        {screen === "analytics" && <Analytics company={company} t={t} lang={lang} />}
        {screen === "payments" && <PaymentsPage company={company} lang={lang} />}
        {(screen === "wallet" && companyAdmin && !siteSuperuser) && <WalletPage company={company} lang={lang} />}
        {(screen === "waba" && companyAdmin && !siteSuperuser) && <WabaPage company={company} lang={lang} />}
        {screen === "widget" && <WidgetPage company={company} lang={lang} />}
        {screen === "support" && <SupportPage company={company} lang={lang} onNavigate={(target) => setPage(target as Page)} />}
        {screen === "integrations" && <IntegrationsPage company={company} lang={lang} />}
        {screen === "billing" && (
          <Billing
            company={company}
            colony={colony}
            tokenLabel={tokenLabel}
            t={t}
            lang={lang}
            onReopenSetup={() => choosePage("onboarding")}
            onOpenCatalog={() => choosePage("catalog")}
            onColony={(code) => {
              const next = colonyCode(code, company);
              sessionStorage.setItem("colony", next);
              setColony(next);
            }}
          />
        )}
        {screen === "users" && <UserConfig t={t} lang={lang} onColony={(code) => setColonyOpen(colonyCode(code))} />}
        {screen === "routing" && <ModelRoute t={t} />}
        {screen === "models" && siteSuperuser && <LlmModels t={t} />}
        {screen === "telemetry" && siteSuperuser && <Telemetry company={company} t={t} />}
      </main>
      {accountOpen && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 pt-[calc(1rem+env(safe-area-inset-top,0px))] pb-[calc(1rem+env(safe-area-inset-bottom,0px))] sm:p-8 sm:pt-[calc(2rem+env(safe-area-inset-top,0px))] sm:pb-[calc(2rem+env(safe-area-inset-bottom,0px))]"
          onClick={() => setAccountOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="account-details-title"
            className="relative mt-6 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift"
            onClick={(event) => event.stopPropagation()}
          >
            <button
              type="button"
              className={"absolute right-4 top-4 rounded bg-slate-800 px-2 py-1 text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-300 " + hoverSlate}
              aria-label={t.close}
              autoFocus
              onClick={() => setAccountOpen(false)}
            >
              ×
            </button>
            <UserDetails
              t={t}
              displayName={displayName}
              email={email}
              username={username}
              contactPhone={contactPhone}
              onContactPhone={(next: string) => { sessionStorage.setItem("contactPhone", next); setContactPhone(next); }}
              company={company}
              companyName={companyName}
              roles={roles}
              logo={bottomLogo}
              canEdit={canChangePhoto(roles)}
              industry={industry}
              lang={lang}
              setLang={setLang}
              onLogo={showLogo}
            />
            <button
              type="button"
              className={"mt-6 rounded-full border border-slate-600 px-4 py-2 text-sm text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-300 " + hoverSlate}
              onClick={() => setAccountOpen(false)}
            >
              {t.usersCancel}
            </button>
          </div>
        </div>
      )}
      {subscriptionExpired && !siteSuperuser && screen !== "billing" && (
        <div className="fixed inset-0 z-[60] flex items-start justify-center bg-slate-950/70 p-4 pt-[calc(1rem+env(safe-area-inset-top,0px))] pb-[calc(1rem+env(safe-area-inset-bottom,0px))]">
          <div role="dialog" aria-modal="true" aria-labelledby="resubscribe-title" className="mt-24 w-full max-w-md rounded-[20px] border border-amber-700/60 bg-card-grad p-5 shadow-lift">
            <h2 id="resubscribe-title" className="text-lg text-white">Your monthly subscription has ended</h2>
            <p className="mt-2 text-sm text-slate-300">Resubscribe to keep using Antcore for this company.</p>
            <button
              type="button"
              className="mt-5 rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105"
              onClick={() => choosePage("billing")}
            >
              Resubscribe
            </button>
          </div>
        </div>
      )}
      {colonyOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 pt-[calc(1rem+env(safe-area-inset-top,0px))] pb-[calc(1rem+env(safe-area-inset-bottom,0px))]" onClick={() => setColonyOpen("")}>
          <div className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-lift" onClick={(event) => event.stopPropagation()}>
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
