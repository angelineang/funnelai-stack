export const TONE_MODE_IDS = [
  "salesfriendly", "salesconsultant", "salescloser", "friendly", "malaysia"
] as const;

/**
 * Deterministic sample preview for the Character picker. This is deliberately
 * not an LLM call and is never sent to a customer; it only shows the owner how
 * the selected tone modes steer benefit, qualifying, objection and CTA wording.
 */
export function tonePreview(selected: string[], sample: string): string {
  const modes = new Set(selected);
  const text = (sample || "").trim();
  const lower = text.toLowerCase();
  const malaysia = modes.has("malaysia");
  const friendly = modes.has("friendly") || modes.has("salesfriendly");
  const sales = modes.has("salesfriendly") || modes.has("salesconsultant") || modes.has("salescloser");
  const objection = /expensive|mahal|too much|think first|fikir dulu|discount|diskaun/.test(lower);
  const booking = /book|booking|appointment|slot|reserve|tempah|janji/.test(lower);
  const price = /price|harga|berapa|how much|cost/.test(lower);

  const hello = malaysia
    ? "Boleh, saya bantu ya."
    : friendly ? "Of course — happy to help." : "Thanks for asking.";
  const lines: string[] = [hello];

  if (objection) {
    lines.push(modes.has("salesconsultant")
      ? "I understand. Let’s first check what result you want and what budget feels comfortable, then I’ll compare only the suitable options honestly — no pressure."
      : modes.has("salescloser")
        ? "Fair point. I won’t invent a discount; the value is getting the right option and a clear next step. If it fits, we can request a slot and our team will confirm it."
        : "No worries, take your time. I can explain what is included so you can judge the value clearly — no pressure and no made-up discount.");
  } else if (booking) {
    lines.push(modes.has("salescloser")
      ? "Great — shall I request your preferred date and time now? I’ll send it to our team to confirm the slot; if a deposit is needed, I’ll share the secure payment step after that."
      : "Sure. Tell me your preferred date and time, and I’ll send the request to our team to confirm — the slot is not promised until they confirm.");
  } else if (price) {
    lines.push(modes.has("salesconsultant")
      ? "The right price depends on what you need, so I’ll use the business price list only. What is your main goal, and when would you like to start?"
      : "I’ll check the exact listed price for you. The benefit is choosing the option that fits your need, not paying for extras you don’t need.");
  } else if (sales) {
    lines.push(modes.has("salesconsultant")
      ? "To recommend properly, what result are you hoping for, and is there any timing or budget constraint I should keep in mind?"
      : modes.has("salescloser")
        ? "Based on what you shared, the clear next step is to request a suitable slot. What date and time works best for you?"
        : "That can help you get a clearer result with less guesswork. What matters most to you — timing, budget, or the outcome?");
  } else if (friendly) {
    lines.push("Tell me a little more about what you need, and I’ll guide you to the best next step.");
  } else {
    lines.push("Tell me what you need, and I’ll help with the next step.");
  }

  if (sales && !booking && !objection) {
    lines.push(malaysia
      ? "Kalau sesuai, saya boleh bantu request slot — team kami akan confirm dulu ya."
      : "If it suits you, I can help request a slot — our team will confirm it first.");
  } else if (malaysia && !lines.join(" ").includes("ya")) {
    lines.push("Bagitahu saya ya, saya bantu step by step.");
  }
  return lines.join(" ");
}
