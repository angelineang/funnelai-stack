/* AntcoreAI embeddable website chat widget.
   Install: <script src="https://antcore.ai/widget.js" data-antcore-key="wk_..." async></script>
   Optional: data-antcore-lang="en|ms|zh" */
(function () {
  "use strict";
  var script = document.currentScript;
  if (!script) return;
  var key = script.getAttribute("data-antcore-key") || "";
  if (!key || window.__antcoreWidget) return;
  window.__antcoreWidget = true;
  var base = (script.src || "").replace(/\/widget\.js.*$/, "") || window.location.origin;
  var lang = (script.getAttribute("data-antcore-lang") || document.documentElement.lang || "en").slice(0, 2).toLowerCase();
  if (["en", "ms", "zh"].indexOf(lang) < 0) lang = "en";

  var T = {
    en: { chat: "Chat with us", send: "Send", type: "Type your message…", consent: "I agree to share my details so the team can reply. See privacy policy.", needConsent: "Please tick consent first.", human: "Talk to a human", humanDone: "Our team has been notified and will reply here shortly.", book: "Book appointment", promo: "Promotions", stamps: "My stamps", phone: "Phone number", check: "Check", name: "Your name (optional)", phoneOpt: "Phone / WhatsApp (optional)", offline: "Chat is unavailable right now.", noPromo: "No promotions right now.", stampNone: "No stamp card found for that phone.", wallet: "Add to Apple / Google Wallet", powered: "Powered by AntcoreAI" },
    ms: { chat: "Sembang dengan kami", send: "Hantar", type: "Taip mesej anda…", consent: "Saya bersetuju berkongsi butiran saya supaya pasukan boleh membalas. Lihat dasar privasi.", needConsent: "Sila tandakan persetujuan dahulu.", human: "Cakap dengan manusia", humanDone: "Pasukan kami telah dimaklumkan dan akan membalas di sini tidak lama lagi.", book: "Tempah janji temu", promo: "Promosi", stamps: "Setem saya", phone: "Nombor telefon", check: "Semak", name: "Nama anda (pilihan)", phoneOpt: "Telefon / WhatsApp (pilihan)", offline: "Sembang tidak tersedia sekarang.", noPromo: "Tiada promosi sekarang.", stampNone: "Tiada kad setem untuk nombor itu.", wallet: "Tambah ke Apple / Google Wallet", powered: "Dikuasakan oleh AntcoreAI" },
    zh: { chat: "与我们聊天", send: "发送", type: "输入您的消息…", consent: "我同意分享我的资料，以便团队回复。查看隐私政策。", needConsent: "请先勾选同意。", human: "转人工客服", humanDone: "我们的团队已收到通知，会尽快在这里回复。", book: "预约", promo: "优惠", stamps: "我的印章", phone: "电话号码", check: "查询", name: "您的姓名（可选）", phoneOpt: "电话 / WhatsApp（可选）", offline: "聊天暂时不可用。", noPromo: "目前没有优惠。", stampNone: "该电话没有印章卡。", wallet: "加入 Apple / Google Wallet", powered: "由 AntcoreAI 提供" }
  }[lang];

  function sessionId() {
    var id = null;
    try { id = window.localStorage.getItem("antcore-widget-session"); } catch (e) {}
    if (!id) {
      id = "s" + Date.now().toString(36) + Math.random().toString(36).slice(2, 12);
      try { window.localStorage.setItem("antcore-widget-session", id); } catch (e) {}
    }
    return id;
  }
  var session = sessionId();
  var cfg = null, lastId = 0, pollTimer = null;

  function api(path, options) {
    return fetch(base + "/api/public/widget/" + encodeURIComponent(key) + path, options).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (body) {
        if (!r.ok) throw new Error(body.message || "Request failed");
        return body;
      });
    });
  }
  function el(tag, style, text) {
    var node = document.createElement(tag);
    if (style) node.style.cssText = style;
    if (text) node.textContent = text;
    return node;
  }

  api("/config").then(function (data) {
    cfg = data;
    if (!cfg.widgetEnabled) return;
    build();
  }).catch(function () { /* stay invisible when off / domain not allowed */ });

  function build() {
    var color = cfg.color || "#0b1426", accent = cfg.accent || "#d8b46a";
    var root = el("div", "position:fixed;right:18px;bottom:18px;z-index:2147483000;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif");
    var bubble = el("button", "width:60px;height:60px;border-radius:50%;border:2px solid " + accent + ";background:" + color + ";color:" + accent + ";font-size:26px;cursor:pointer;box-shadow:0 10px 30px rgba(0,0,0,.35)", "💬");
    bubble.setAttribute("aria-label", T.chat);
    var panel = el("div", "display:none;width:min(360px,calc(100vw - 24px));height:min(560px,calc(100vh - 100px));background:#0b1426;color:#f5eedd;border:1px solid rgba(216,180,106,.4);border-radius:20px;overflow:hidden;box-shadow:0 24px 60px rgba(0,0,0,.5);flex-direction:column");
    root.appendChild(panel); root.appendChild(bubble);
    document.body.appendChild(root);

    var head = el("div", "background:" + color + ";padding:14px 16px;display:flex;gap:10px;align-items:center;border-bottom:1px solid rgba(216,180,106,.35)");
    if (cfg.logoUrl) {
      var img = el("img", "width:36px;height:36px;border-radius:50%;object-fit:cover;background:#fff");
      img.src = cfg.logoUrl; img.alt = "";
      head.appendChild(img);
    }
    var title = el("div", "flex:1;min-width:0");
    title.appendChild(el("div", "font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis", cfg.businessName || T.chat));
    title.appendChild(el("div", "font-size:11px;opacity:.75", T.powered));
    head.appendChild(title);
    var close = el("button", "background:none;border:0;color:inherit;font-size:20px;cursor:pointer", "×");
    head.appendChild(close);
    panel.appendChild(head);

    var tabs = el("div", "display:flex;gap:6px;padding:10px 12px 0");
    panel.appendChild(tabs);
    var body = el("div", "flex:1;overflow-y:auto;padding:12px;display:flex;flex-direction:column;gap:8px");
    panel.appendChild(body);

    var views = {};
    ["chat", "promo", "stamps"].forEach(function (id) {
      var btn = el("button", "flex:1;border-radius:999px;border:1px solid rgba(216,180,106,.4);background:transparent;color:#f1dba4;padding:6px 4px;font-size:12px;cursor:pointer", T[id === "chat" ? "chat" : id]);
      btn.onclick = function () { show(id); };
      tabs.appendChild(btn);
      views[id] = btn;
    });
    if (cfg.bookingPageEnabled) {
      var bookBtn = el("a", "flex:1;text-align:center;text-decoration:none;border-radius:999px;background:" + accent + ";color:#1a1206;padding:6px 4px;font-size:12px;font-weight:700", T.book);
      bookBtn.href = cfg.bookingUrl; bookBtn.target = "_blank"; bookBtn.rel = "noopener";
      tabs.appendChild(bookBtn);
    }

    function bubbleMsg(text, mine, who) {
      var wrap = el("div", "display:flex;flex-direction:column;align-items:" + (mine ? "flex-end" : "flex-start"));
      if (who) wrap.appendChild(el("div", "font-size:10px;opacity:.65;margin:0 4px 2px", who));
      wrap.appendChild(el("div", "max-width:85%;padding:9px 12px;border-radius:16px;font-size:14px;line-height:1.45;white-space:pre-wrap;word-break:break-word;" +
        (mine ? "background:" + accent + ";color:#1a1206;border-bottom-right-radius:4px" : "background:#16233d;color:#f5eedd;border:1px solid rgba(216,180,106,.25);border-bottom-left-radius:4px"), text));
      body.appendChild(wrap);
      body.scrollTop = body.scrollHeight;
      return wrap;
    }

    // ---- chat view ----
    var chatView = el("div", "display:flex;flex-direction:column;gap:8px");
    var nameInput = el("input", inputStyle()); nameInput.placeholder = T.name;
    var phoneInput = el("input", inputStyle()); phoneInput.placeholder = T.phoneOpt; phoneInput.type = "tel";
    var hp = el("input", "position:absolute;left:-9999px;width:1px;height:1px;opacity:0"); hp.tabIndex = -1; hp.autocomplete = "off";
    var consentWrap = el("label", "display:flex;gap:8px;font-size:12px;line-height:1.4;align-items:flex-start;cursor:pointer");
    var consent = el("input", "margin-top:2px"); consent.type = "checkbox";
    var consentText = el("span", "", cfg.consentText || T.consent);
    var privacy = el("a", "color:" + accent, "Privacy");
    privacy.href = base + "/privacy"; privacy.target = "_blank"; privacy.rel = "noopener";
    consentText.appendChild(document.createTextNode(" ")); consentText.appendChild(privacy);
    consentWrap.appendChild(consent); consentWrap.appendChild(consentText);
    chatView.appendChild(nameInput); chatView.appendChild(phoneInput);
    chatView.appendChild(consentWrap); chatView.appendChild(hp);
    var humanBtn = el("button", ghostStyle(accent), T.human);
    chatView.appendChild(humanBtn);

    var foot = el("div", "display:flex;gap:8px;padding:10px 12px;border-top:1px solid rgba(216,180,106,.3)");
    var input = el("input", inputStyle() + ";flex:1"); input.placeholder = T.type;
    var sendBtn = el("button", "border:0;border-radius:999px;background:" + accent + ";color:#1a1206;font-weight:700;padding:0 18px;cursor:pointer", T.send);
    foot.appendChild(input); foot.appendChild(sendBtn);
    panel.appendChild(foot);

    function inputStyle() { return "width:100%;box-sizing:border-box;border-radius:12px;border:1px solid rgba(216,180,106,.35);background:#101c33;color:#f5eedd;padding:10px 12px;font-size:14px"; }
    function ghostStyle(a) { return "border-radius:999px;border:1px solid " + a + ";background:transparent;color:#f1dba4;padding:8px;cursor:pointer;font-size:13px"; }

    function payload(extra) {
      var out = { sessionId: session, consent: consent.checked, name: nameInput.value, phone: phoneInput.value, hp: hp.value };
      for (var k in extra) out[k] = extra[k];
      return out;
    }
    function post(path, data) {
      return api(path, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data) });
    }
    function send() {
      var text = input.value.trim();
      if (!text) return;
      if (!consent.checked) { bubbleMsg(T.needConsent, false); return; }
      input.value = "";
      bubbleMsg(text, true);
      var typing = bubbleMsg("…", false);
      post("/chat", payload({ message: text })).then(function (res) {
        typing.remove();
        if (res.reply) bubbleMsg(res.reply, false);
        if (res.handover) bubbleMsg(T.humanDone, false);
        startPolling();
      }).catch(function (e) { typing.remove(); bubbleMsg(e.message || T.offline, false); });
    }
    sendBtn.onclick = send;
    input.addEventListener("keydown", function (e) { if (e.key === "Enter") send(); });
    humanBtn.onclick = function () {
      if (!consent.checked) { bubbleMsg(T.needConsent, false); return; }
      post("/handover", payload({})).then(function () { bubbleMsg(T.humanDone, false); startPolling(); })
        .catch(function (e) { bubbleMsg(e.message || T.offline, false); });
    };

    function startPolling() {
      if (pollTimer) return;
      pollTimer = setInterval(function () {
        api("/messages?sessionId=" + encodeURIComponent(session) + "&afterId=" + lastId).then(function (res) {
          (res.messages || []).forEach(function (m) { bubbleMsg(m.text, false, m.from === "staff" ? "Team" : ""); });
          if (res.lastId) lastId = res.lastId;
        }).catch(function () {});
      }, 5000);
    }

    // ---- promo / stamps views ----
    function show(id) {
      body.innerHTML = "";
      foot.style.display = id === "chat" ? "flex" : "none";
      Object.keys(views).forEach(function (k) {
        views[k].style.background = k === id ? accent : "transparent";
        views[k].style.color = k === id ? "#1a1206" : "#f1dba4";
        views[k].style.fontWeight = k === id ? "700" : "400";
      });
      if (id === "chat") {
        if (cfg.greeting) bubbleMsg(cfg.greeting, false);
        body.appendChild(chatView);
      } else if (id === "promo") {
        var promos = cfg.promotions || [];
        if (!promos.length) bubbleMsg(T.noPromo, false);
        promos.forEach(function (p) {
          bubbleMsg("🎁 " + p.title + (p.details ? "\n" + p.details : "") + (p.endsOn ? "\n→ " + p.endsOn : ""), false);
        });
        (cfg.stampPrograms || []).forEach(function (p) {
          bubbleMsg("⭐ " + (p.name || p.event || "Stamp card") + " — " + (p.goal || "") + (p.reward ? " · " + p.reward : ""), false);
        });
      } else {
        var phone = el("input", inputStyle()); phone.placeholder = T.phone; phone.type = "tel";
        var check = el("button", "border:0;border-radius:999px;background:" + accent + ";color:#1a1206;font-weight:700;padding:10px;cursor:pointer", T.check);
        body.appendChild(phone); body.appendChild(check);
        check.onclick = function () {
          api("/stamp?phone=" + encodeURIComponent(phone.value)).then(function (res) {
            if (!res.found || !(res.cards || []).length) { bubbleMsg(T.stampNone, false); return; }
            res.cards.forEach(function (c) {
              bubbleMsg("⭐ " + (c.name || c.title || "Stamp card") + ": " + (c.stamps || 0) + "/" + (c.goal || "?") +
                (c.reward ? "\n" + c.reward : "") + (c.status ? "\n" + c.status : "") +
                (c.walletUrl ? "\n" + T.wallet + ": " + c.walletUrl : ""), false);
            });
          }).catch(function (e) { bubbleMsg(e.message || T.offline, false); });
        };
      }
    }

    var open = false;
    bubble.onclick = function () {
      open = !open;
      panel.style.display = open ? "flex" : "none";
      bubble.style.display = open ? "none" : "block";
      if (open && !body.children.length) show("chat");
    };
    close.onclick = function () { open = false; panel.style.display = "none"; bubble.style.display = "block"; };
  }
})();
