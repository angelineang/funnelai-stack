(function () {
  var mounted = false;

  function signedIn() {
    try {
      return !!sessionStorage.getItem("token");
    } catch (e) {
      return false;
    }
  }

  function unmount() {
    var root = document.getElementById("antcore-guide");
    var style = document.getElementById("antcore-guide-style");
    if (root) root.remove();
    if (style) style.remove();
    mounted = false;
  }

  function mount() {
    if (mounted || document.getElementById("antcore-guide") || !signedIn()) return;
    mounted = true;

  var css = ""
    + "#antcore-guide{position:fixed;right:18px;bottom:18px;z-index:45;font-family:Manrope,Segoe UI,sans-serif}"
    + "#antcore-guide *{box-sizing:border-box}"
    + "#antcore-guide .ag-btn{width:56px;height:56px;border:0;border-radius:50%;cursor:pointer;"
    + "background:linear-gradient(135deg,#f6e2ad,#d8b46a 45%,#9c7838);color:#1a1206;"
    + "box-shadow:0 12px 28px -12px rgba(216,180,106,.8);display:grid;place-items:center;"
    + "transition:background .15s ease,color .15s ease,box-shadow .15s ease,transform .15s ease}"
    + "#antcore-guide .ag-btn:hover{background:linear-gradient(135deg,#1c325c,#0c1730);color:#f1dba4;"
    + "box-shadow:0 14px 32px -10px rgba(241,219,164,.7);transform:translateY(-2px)}"
    + "#antcore-guide .ag-btn:focus-visible{outline:2px solid #f1dba4;outline-offset:3px}"
    + "#antcore-guide .ag-panel{display:none;position:absolute;right:0;bottom:68px;width:min(340px,calc(100vw - 28px));"
    + "max-height:min(70vh,520px);overflow:hidden;border-radius:20px;border:1px solid rgba(216,180,106,.28);"
    + "background:linear-gradient(180deg,#101c35,#081022);color:#f4eee2;"
    + "box-shadow:0 28px 60px -24px rgba(0,0,0,.75);flex-direction:column}"
    + "#antcore-guide.on .ag-panel{display:flex}"
    + "#antcore-guide .ag-head{display:flex;align-items:center;justify-content:space-between;gap:8px;padding:14px 14px 8px}"
    + "#antcore-guide .ag-head strong{font:600 16px/1.2 'Cormorant Garamond',Georgia,serif;font-size:22px}"
    + "#antcore-guide .ag-head span{display:block;color:#a9b0bf;font-size:12px;font-weight:500}"
    + "#antcore-guide .ag-x{width:36px;height:36px;border:0;border-radius:50%;background:transparent;color:#a9b0bf;font-size:22px;cursor:pointer}"
    + "#antcore-guide .ag-log{flex:1;overflow:auto;padding:4px 14px 8px;display:flex;flex-direction:column;gap:8px}"
    + "#antcore-guide .ag-msg{max-width:92%;padding:8px 12px;border-radius:14px;font-size:14px;line-height:1.45;white-space:pre-wrap}"
    + "#antcore-guide .ag-bot{align-self:flex-start;background:rgba(255,255,255,.05);border:1px solid rgba(216,180,106,.16)}"
    + "#antcore-guide .ag-me{align-self:flex-end;background:linear-gradient(135deg,#f6e2ad,#d8b46a);color:#1a1206}"
    + "#antcore-guide .ag-chips{display:flex;flex-wrap:wrap;gap:6px;padding:0 14px 8px}"
    + "#antcore-guide .ag-chips button{border:1px solid rgba(216,180,106,.4);background:transparent;color:#f1dba4;"
    + "border-radius:999px;padding:6px 10px;font:600 12px Manrope,Segoe UI,sans-serif;cursor:pointer}"
    + "#antcore-guide form{display:flex;gap:8px;padding:10px 12px 12px;border-top:1px solid rgba(216,180,106,.16)}"
    + "#antcore-guide input{flex:1;min-width:0;border-radius:999px;border:1px solid rgba(216,180,106,.28);"
    + "background:rgba(255,255,255,.04);color:#f4eee2;padding:10px 14px;font:14px Manrope,Segoe UI,sans-serif}"
    + "#antcore-guide form button{border:0;border-radius:999px;padding:0 14px;cursor:pointer;"
    + "background:linear-gradient(135deg,#f6e2ad,#d8b46a 45%,#9c7838);color:#1a1206;font:600 13px Manrope,Segoe UI,sans-serif}"
    + "#antcore-guide form button:disabled,#antcore-guide input:disabled{opacity:.6;cursor:default}";

  var style = document.createElement("style");
  style.id = "antcore-guide-style";
  style.textContent = css;
  document.head.appendChild(style);

  var root = document.createElement("div");
  root.id = "antcore-guide";
  root.innerHTML = ""
    + '<button type="button" class="ag-btn" aria-label="Ask how to use Antcore" aria-expanded="false">'
    + '<svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true">'
    + '<path d="M5 6.5A3.5 3.5 0 0 1 8.5 3h7A3.5 3.5 0 0 1 19 6.5v6A3.5 3.5 0 0 1 15.5 16H12l-4 4v-4H8.5A3.5 3.5 0 0 1 5 12.5v-6z"/>'
    + '</svg></button>'
    + '<div class="ag-panel" role="dialog" aria-label="Antcore guide">'
    + '<div class="ag-head"><div><strong>Guide</strong><span>How to use this site</span></div>'
    + '<button type="button" class="ag-x" aria-label="Close">×</button></div>'
    + '<div class="ag-log"></div>'
    + '<div class="ag-chips"></div>'
    + '<form><input type="text" maxlength="400" placeholder="Ask how to use Antcore" aria-label="Your question">'
    + '<button type="submit">Ask</button></form></div>';
  document.body.appendChild(root);

  var openBtn = root.querySelector(".ag-btn");
  var log = root.querySelector(".ag-log");
  var chips = root.querySelector(".ag-chips");
  var form = root.querySelector("form");
  var input = root.querySelector("input");
  var busy = false;
  var starters = ["How do I sign in?", "How does booking work?", "Where is the stamp card?"];

  function add(text, mine) {
    var row = document.createElement("div");
    row.className = "ag-msg " + (mine ? "ag-me" : "ag-bot");
    row.textContent = text;
    log.appendChild(row);
    log.scrollTop = log.scrollHeight;
  }

  function setOpen(on) {
    root.classList.toggle("on", on);
    openBtn.setAttribute("aria-expanded", on ? "true" : "false");
    if (on && !log.childNodes.length) {
      add("I can walk you through sign-in, booking, the stamp card, handover, and training the bot.", false);
      input.focus();
    }
  }

  openBtn.addEventListener("click", function () { setOpen(!root.classList.contains("on")); });
  root.querySelector(".ag-x").addEventListener("click", function () { setOpen(false); });

  starters.forEach(function (label) {
    var chip = document.createElement("button");
    chip.type = "button";
    chip.textContent = label;
    chip.addEventListener("click", function () { ask(label); });
    chips.appendChild(chip);
  });

  form.addEventListener("submit", function (event) {
    event.preventDefault();
    ask(input.value);
  });

  function ask(text) {
    var question = String(text || "").trim();
    if (!question || busy) return;
    setOpen(true);
    add(question, true);
    input.value = "";
    busy = true;
    input.disabled = true;
    fetch("/api/site-guide", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ question: question })
    }).then(function (response) {
      return response.json().then(function (body) {
        if (!response.ok) throw new Error(body && body.message ? body.message : "The guide did not answer.");
        return body;
      });
    }).then(function (body) {
      add((body && body.answer) || "I only explain how to use this site.", false);
    }).catch(function () {
      add("The guide is not reachable. Press Sign in, or write to admin@antcore.ai.", false);
    }).then(function () {
      busy = false;
      input.disabled = false;
      input.focus();
    });
  }
  }

  function sync() {
    if (signedIn()) mount();
    else unmount();
  }

  sync();
  window.addEventListener("antcore-session", sync);
  window.addEventListener("storage", sync);
  setInterval(sync, 400);
})();
