import type { Lang } from "./types";

export type BusinessType = "SERVICE" | "RETAIL" | "HYBRID";

export const BUSINESS_TYPES: BusinessType[] = ["SERVICE", "RETAIL", "HYBRID"];

/** Customer WhatsApp menu options in order, mirroring the server rule. */
export function menuOptions(type: string | null | undefined): string[] {
  if (type === "RETAIL") return ["shop", "team"];
  if (type === "HYBRID") return ["book", "shop", "team"];
  return ["book", "team"];
}

export function canShop(type: string | null | undefined): boolean {
  return type === "RETAIL" || type === "HYBRID";
}

/** Service menu / booking fields show for Service, Hybrid and unset. */
export function showServiceMenu(type: string | null | undefined): boolean {
  return type !== "RETAIL";
}

/** Products, delivery fee, cart recovery show only when shopping is on. */
export function showShopSections(type: string | null | undefined): boolean {
  return canShop(type);
}

export function cartTotalRm(items: { quantity: number; priceRm: number }[],
                            deliveryFeeRm: number, fulfilment: string): number {
  const subtotal = items.reduce((sum, item) => sum + item.quantity * item.priceRm, 0);
  const fee = fulfilment === "DELIVERY" ? deliveryFeeRm : 0;
  return Math.round((subtotal + fee) * 100) / 100;
}

export function rm(value: unknown): string {
  const n = typeof value === "number" ? value : Number(value);
  return "RM" + (Number.isFinite(n) ? n : 0).toFixed(2);
}

const copy = {
  en: {
    title: "Catalog",
    intro: "One home for your business type, service menu, products and product orders. The WhatsApp menu follows the type you choose here.",
    typeTitle: "Business type",
    typeNote: "Owner/admin only. Auto-detect only suggests — nothing changes until you save a type.",
    notChosen: "Not chosen yet — customers keep the current booking menu.",
    hiddenService: "Products, delivery fee and abandoned-cart recovery are hidden because this is a Service business. Existing products and orders are kept, not deleted.",
    hiddenRetail: "Service menu and booking fields are hidden because this is a Retail business. Existing services are kept, not deleted.",
    previewOnly: "Preview only — save the business type to apply this menu on WhatsApp.",
    service: "Service",
    serviceDesc: "Bookings only, like a clinic. No retail cart in chat.",
    retail: "Retail",
    retailDesc: "Products, cart, delivery or pickup, then checkout.",
    hybrid: "Hybrid",
    hybridDesc: "Booking first; products are an add-on to the booking.",
    suggestion: "Suggested from your setup",
    confidenceHigh: "strong evidence",
    confidenceMedium: "mixed evidence",
    confidenceLow: "from knowledge wording only",
    evidence: "Evidence",
    services: "booking services",
    withDuration: "with duration",
    products: "products",
    withSkuStock: "with SKU/stock",
    knowledgeSignals: "knowledge signals (service/retail)",
    useSuggestion: "Use suggestion",
    deliveryFee: "Delivery fee (RM, 0 = free)",
    recoveryHours: "Abandoned cart recovery after (hours)",
    saveType: "Save business type",
    saved: "Saved. The WhatsApp menu now follows this type.",
    menuPreview: "Customer WhatsApp menu",
    book: "Book treatment",
    shop: "Shop products",
    team: "Talk to team",
    serviceMenu: "Service menu",
    serviceMenuNote: "From Booking calendar — edit duration and price there. This list is the same source the bot quotes.",
    noServices: "No booking services yet. Add them in Booking calendar.",
    minutes: "min",
    priceNotSet: "price not set",
    inactive: "inactive",
    productsTitle: "Products",
    productsNote: "The price here is the only price the bot quotes and the cart charges.",
    addProduct: "Add product",
    editProduct: "Edit",
    name: "Product name",
    sku: "SKU (optional)",
    price: "Price (RM)",
    stock: "Stock (blank = not tracked)",
    description: "Description (optional)",
    delivery: "Delivery",
    pickup: "Pickup",
    active: "Active",
    saveProduct: "Save product",
    cancel: "Cancel",
    noProducts: "No products yet.",
    stockNotTracked: "stock not tracked",
    outOfStock: "out of stock",
    knowledgePrices: "Prices found in Train the bot (reference only)",
    knowledgePricesNote: "The bot never charges from knowledge text. Copy the price into a product or booking service above so there is one source.",
    paymentTitle: "Payment methods",
    stripeReady: "Stripe is set up for this company.",
    stripeNotSetUp: "Stripe is not set up yet — set it up in Payments before confirming orders. No payment link can be created until then.",
    fpxNote: "FPX appears on the Stripe Checkout page only if enabled in your Stripe Dashboard (Settings → Payments). If Stripe rejects it, the link falls back to card and the order says why.",
    duitNowNote: "DuitNow is not a Stripe Checkout payment method, so it is not offered here. FPX is the bank-transfer option on Stripe.",
    orders: "Carts & orders",
    noOrders: "No carts or orders yet. Customers start by replying \"shop\" on WhatsApp.",
    confirmOrder: "Confirm & create payment link",
    confirmFull: "Full payment",
    confirmDeposit: "Deposit",
    cancelOrder: "Cancel order",
    copyLink: "Copy payment link",
    copied: "Copied",
    ownerOnly: "Only the owner/admin can change the business type, products, or confirm orders. You can view everything here.",
    recovery: "Abandoned-cart recovery message",
    recoveryNote: "Not auto-sent. Outside WhatsApp's 24-hour window, send it with an approved template via WhatsApp Campaigns.",
    bookingAddon: "Booking add-on",
    warnings: {
      openCartsKept: "Open carts were kept for history; customers can no longer check out as Service. Cancel them below if needed.",
      servicesHiddenFromMenu: "Booking services stay saved but leave the customer menu as Retail.",
      productsHiddenFromMenu: "Products stay saved but leave the customer menu as Service."
    } as Record<string, string>,
    status: {
      OPEN: "Shopping", PENDING_OWNER_CONFIRM: "Waiting owner confirm",
      PAYMENT_LINK_SENT: "Payment link created", ABANDONED: "Abandoned (recovery due)",
      CANCELLED: "Cancelled"
    } as Record<string, string>
  },
  ms: {
    title: "Katalog",
    intro: "Satu tempat untuk jenis perniagaan, menu servis, produk dan pesanan produk. Menu WhatsApp ikut jenis yang anda pilih di sini.",
    typeTitle: "Jenis perniagaan",
    typeNote: "Pemilik/admin sahaja. Pengesanan automatik hanya mencadang — tiada perubahan sehingga anda simpan jenis.",
    notChosen: "Belum dipilih — pelanggan kekal dengan menu tempahan semasa.",
    hiddenService: "Produk, caj penghantaran dan pemulihan troli terbengkalai disembunyikan kerana ini perniagaan Servis. Produk dan pesanan sedia ada dikekalkan, tidak dipadam.",
    hiddenRetail: "Menu servis dan medan tempahan disembunyikan kerana ini perniagaan Runcit. Servis sedia ada dikekalkan, tidak dipadam.",
    previewOnly: "Pratonton sahaja — simpan jenis perniagaan untuk guna menu ini di WhatsApp.",
    service: "Servis",
    serviceDesc: "Tempahan sahaja, seperti klinik. Tiada troli runcit dalam chat.",
    retail: "Runcit",
    retailDesc: "Produk, troli, penghantaran atau ambil sendiri, kemudian checkout.",
    hybrid: "Hibrid",
    hybridDesc: "Tempahan dahulu; produk ialah tambahan pada tempahan.",
    suggestion: "Cadangan dari setup anda",
    confidenceHigh: "bukti kukuh",
    confidenceMedium: "bukti bercampur",
    confidenceLow: "dari perkataan knowledge sahaja",
    evidence: "Bukti",
    services: "servis tempahan",
    withDuration: "dengan tempoh",
    products: "produk",
    withSkuStock: "dengan SKU/stok",
    knowledgeSignals: "isyarat knowledge (servis/runcit)",
    useSuggestion: "Guna cadangan",
    deliveryFee: "Caj penghantaran (RM, 0 = percuma)",
    recoveryHours: "Pemulihan troli terbengkalai selepas (jam)",
    saveType: "Simpan jenis perniagaan",
    saved: "Disimpan. Menu WhatsApp kini ikut jenis ini.",
    menuPreview: "Menu WhatsApp pelanggan",
    book: "Tempah rawatan",
    shop: "Beli produk",
    team: "Cakap dengan pasukan",
    serviceMenu: "Menu servis",
    serviceMenuNote: "Dari Kalendar tempahan — edit tempoh dan harga di sana. Senarai ini sumber sama yang bot sebut.",
    noServices: "Tiada servis tempahan lagi. Tambah dalam Kalendar tempahan.",
    minutes: "min",
    priceNotSet: "harga belum ditetapkan",
    inactive: "tidak aktif",
    productsTitle: "Produk",
    productsNote: "Harga di sini satu-satunya harga yang bot sebut dan troli caj.",
    addProduct: "Tambah produk",
    editProduct: "Edit",
    name: "Nama produk",
    sku: "SKU (pilihan)",
    price: "Harga (RM)",
    stock: "Stok (kosong = tidak dijejak)",
    description: "Penerangan (pilihan)",
    delivery: "Penghantaran",
    pickup: "Ambil sendiri",
    active: "Aktif",
    saveProduct: "Simpan produk",
    cancel: "Batal",
    noProducts: "Tiada produk lagi.",
    stockNotTracked: "stok tidak dijejak",
    outOfStock: "stok habis",
    knowledgePrices: "Harga dalam Train the bot (rujukan sahaja)",
    knowledgePricesNote: "Bot tidak pernah caj dari teks knowledge. Salin harga ke produk atau servis tempahan di atas supaya satu sumber sahaja.",
    paymentTitle: "Kaedah pembayaran",
    stripeReady: "Stripe telah disetup untuk syarikat ini.",
    stripeNotSetUp: "Stripe belum disetup — setup dalam Pembayaran sebelum sahkan pesanan. Pautan pembayaran tidak boleh dicipta sehingga itu.",
    fpxNote: "FPX hanya muncul pada halaman Stripe Checkout jika dihidupkan dalam Stripe Dashboard anda (Settings → Payments). Jika Stripe menolak, pautan kembali kepada kad dan pesanan menyatakan sebabnya.",
    duitNowNote: "DuitNow bukan kaedah pembayaran Stripe Checkout, jadi ia tidak ditawarkan di sini. FPX ialah pilihan pindahan bank pada Stripe.",
    orders: "Troli & pesanan",
    noOrders: "Tiada troli atau pesanan lagi. Pelanggan mula dengan balas \"shop\" di WhatsApp.",
    confirmOrder: "Sahkan & cipta pautan pembayaran",
    confirmFull: "Bayaran penuh",
    confirmDeposit: "Deposit",
    cancelOrder: "Batal pesanan",
    copyLink: "Salin pautan pembayaran",
    copied: "Disalin",
    ownerOnly: "Hanya pemilik/admin boleh tukar jenis perniagaan, produk, atau sahkan pesanan. Anda boleh lihat semua di sini.",
    recovery: "Mesej pemulihan troli terbengkalai",
    recoveryNote: "Tidak dihantar automatik. Di luar tetingkap 24 jam WhatsApp, hantar dengan templat diluluskan melalui WhatsApp Campaigns.",
    bookingAddon: "Tambahan tempahan",
    warnings: {
      openCartsKept: "Troli terbuka disimpan untuk sejarah; pelanggan tidak lagi boleh checkout sebagai Servis. Batalkan di bawah jika perlu.",
      servicesHiddenFromMenu: "Servis tempahan kekal disimpan tetapi keluar dari menu pelanggan sebagai Runcit.",
      productsHiddenFromMenu: "Produk kekal disimpan tetapi keluar dari menu pelanggan sebagai Servis."
    } as Record<string, string>,
    status: {
      OPEN: "Sedang membeli", PENDING_OWNER_CONFIRM: "Menunggu pengesahan pemilik",
      PAYMENT_LINK_SENT: "Pautan pembayaran dicipta", ABANDONED: "Terbengkalai (pemulihan)",
      CANCELLED: "Dibatalkan"
    } as Record<string, string>
  },
  zh: {
    title: "目录",
    intro: "业务类型、服务菜单、产品和产品订单都在这里。WhatsApp 菜单会跟随您在这里选择的类型。",
    typeTitle: "业务类型",
    typeNote: "仅限店主/管理员。自动检测只提供建议——保存类型之前不会有任何改变。",
    notChosen: "尚未选择——客户继续使用目前的预约菜单。",
    hiddenService: "因为这是服务型商家，产品、配送费和弃购物车恢复已隐藏。现有产品和订单会保留，不会删除。",
    hiddenRetail: "因为这是零售型商家，服务菜单和预约字段已隐藏。现有服务会保留，不会删除。",
    previewOnly: "仅预览 — 保存商家类型后才会应用到 WhatsApp 菜单。",
    service: "服务",
    serviceDesc: "只接受预约，像诊所一样。聊天中没有零售购物车。",
    retail: "零售",
    retailDesc: "产品、购物车、配送或自取，然后结账。",
    hybrid: "混合",
    hybridDesc: "先预约；产品是预约的加购。",
    suggestion: "根据您的设置建议",
    confidenceHigh: "证据充分",
    confidenceMedium: "证据混合",
    confidenceLow: "仅来自知识库文字",
    evidence: "证据",
    services: "个预约服务",
    withDuration: "个有时长",
    products: "个产品",
    withSkuStock: "个有 SKU/库存",
    knowledgeSignals: "知识库信号（服务/零售）",
    useSuggestion: "使用建议",
    deliveryFee: "配送费（RM，0 = 免费）",
    recoveryHours: "购物车放弃挽回时间（小时）",
    saveType: "保存业务类型",
    saved: "已保存。WhatsApp 菜单现在跟随这个类型。",
    menuPreview: "客户 WhatsApp 菜单",
    book: "预约护理",
    shop: "购买产品",
    team: "联系团队",
    serviceMenu: "服务菜单",
    serviceMenuNote: "来自预约日历——在那里编辑时长和价格。这个列表和机器人报价是同一来源。",
    noServices: "还没有预约服务。在预约日历中添加。",
    minutes: "分钟",
    priceNotSet: "未设置价格",
    inactive: "已停用",
    productsTitle: "产品",
    productsNote: "这里的价格是机器人报价和购物车收费的唯一价格。",
    addProduct: "添加产品",
    editProduct: "编辑",
    name: "产品名称",
    sku: "SKU（可选）",
    price: "价格（RM）",
    stock: "库存（留空 = 不跟踪）",
    description: "描述（可选）",
    delivery: "配送",
    pickup: "自取",
    active: "启用",
    saveProduct: "保存产品",
    cancel: "取消",
    noProducts: "还没有产品。",
    stockNotTracked: "不跟踪库存",
    outOfStock: "缺货",
    knowledgePrices: "Train the bot 中的价格（仅供参考）",
    knowledgePricesNote: "机器人从不按知识库文字收费。把价格复制到上面的产品或预约服务，保持单一来源。",
    paymentTitle: "付款方式",
    stripeReady: "这家公司的 Stripe 已设置。",
    stripeNotSetUp: "Stripe 还没有设置——确认订单前先在付款页面设置。在此之前无法创建付款链接。",
    fpxNote: "FPX 只在您的 Stripe Dashboard（Settings → Payments）启用后才出现在 Stripe Checkout 页面。若 Stripe 拒绝，链接会改为仅银行卡，订单会说明原因。",
    duitNowNote: "DuitNow 不是 Stripe Checkout 的付款方式，所以这里不提供。FPX 是 Stripe 上的银行转账选项。",
    orders: "购物车与订单",
    noOrders: "还没有购物车或订单。客户在 WhatsApp 回复「产品」开始。",
    confirmOrder: "确认并创建付款链接",
    confirmFull: "全款",
    confirmDeposit: "订金",
    cancelOrder: "取消订单",
    copyLink: "复制付款链接",
    copied: "已复制",
    ownerOnly: "只有店主/管理员可以更改业务类型、产品或确认订单。您可以在这里查看全部。",
    recovery: "放弃购物车挽回消息",
    recoveryNote: "不会自动发送。超出 WhatsApp 24 小时窗口时，请通过 WhatsApp Campaigns 用已批准模板发送。",
    bookingAddon: "预约加购",
    warnings: {
      openCartsKept: "未结账购物车已保留作历史；客户作为服务类型不能再结账。如有需要可在下方取消。",
      servicesHiddenFromMenu: "预约服务仍保留，但作为零售类型会离开客户菜单。",
      productsHiddenFromMenu: "产品仍保留，但作为服务类型会离开客户菜单。"
    } as Record<string, string>,
    status: {
      OPEN: "购物中", PENDING_OWNER_CONFIRM: "等待店主确认",
      PAYMENT_LINK_SENT: "已创建付款链接", ABANDONED: "已放弃（待挽回）",
      CANCELLED: "已取消"
    } as Record<string, string>
  }
};

export type CatalogCopy = typeof copy.en;

export function catalogCopy(lang: Lang): CatalogCopy {
  return copy[lang] || copy.en;
}

export function typeLabel(type: string | null | undefined, lang: Lang): string {
  const s = catalogCopy(lang);
  if (type === "RETAIL") return s.retail;
  if (type === "HYBRID") return s.hybrid;
  if (type === "SERVICE") return s.service;
  return s.notChosen;
}
