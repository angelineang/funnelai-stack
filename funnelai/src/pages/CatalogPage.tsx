import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { isDirty, submitDisabled } from "../lib/dirty";
import { SkeletonCards } from "../components/Skeleton";
import { hoverSlate } from "../lib/hover";
import {
  BUSINESS_TYPES, canShop, catalogCopy, menuOptions, rm, showServiceMenu, showShopSections, typeLabel
} from "../lib/catalog";
import type { Lang } from "../lib/types";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";

function when(value: unknown) {
  if (!value) return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString("en-GB", {
    timeZone: "Asia/Kuala_Lumpur", day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit"
  });
}

type ProductForm = {
  id: number | null; name: string; sku: string; priceRm: string; stockQty: string;
  description: string; deliveryAvailable: boolean; pickupAvailable: boolean; active: boolean;
};

const emptyProduct: ProductForm = {
  id: null, name: "", sku: "", priceRm: "", stockQty: "", description: "",
  deliveryAvailable: true, pickupAvailable: true, active: true
};

export function CatalogPage({ company, lang, onNavigate }: {
  company: string; lang: Lang; onNavigate?: (target: string) => void;
}) {
  const s = catalogCopy(lang);
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [loading, setLoading] = useState(true);
  const [typeForm, setTypeForm] = useState<any>({ businessType: "", deliveryFeeRm: "0", recoveryHours: "4" });
  const [typeSaved, setTypeSaved] = useState<any>(null);
  const [warnings, setWarnings] = useState<string[]>([]);
  const [productForm, setProductForm] = useState<ProductForm | null>(null);
  const [confirmKind, setConfirmKind] = useState<Record<string, string>>({});
  const [copied, setCopied] = useState("");

  const canManage = data?.canManage === true;
  const businessType: string | null = data?.businessType || null;
  const suggestion = data?.suggestion || {};
  const evidence = suggestion.evidence || {};
  const previewType = typeForm.businessType || businessType;
  const showService = showServiceMenu(previewType);
  const showShop = showShopSections(previewType);
  const hasCarts = (data?.carts || []).length > 0;

  async function load() {
    const out = await api("/api/catalog/" + company);
    setData(out);
    const form = {
      businessType: out.businessType || "",
      deliveryFeeRm: String(out.deliveryFeeRm ?? 0),
      recoveryHours: String(out.recoveryHours ?? 4)
    };
    setTypeForm(form);
    setTypeSaved(form);
    return out;
  }

  useEffect(() => {
    let alive = true;
    setLoading(true);
    load().catch((e: any) => { if (alive) setError(e.message || "Load failed"); })
      .finally(() => { if (alive) setLoading(false); });
    return () => { alive = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  async function run(key: string, action: () => Promise<void>) {
    setBusy(key); setError(""); setNote("");
    try {
      await action();
    } catch (e: any) {
      setError(e.message || "Failed");
    } finally {
      setBusy("");
    }
  }

  function saveType() {
    return run("type", async () => {
      const out = await api("/api/catalog/" + company + "/business-type", {
        method: "POST",
        body: JSON.stringify({
          businessType: typeForm.businessType,
          deliveryFeeRm: Number(typeForm.deliveryFeeRm || 0),
          recoveryHours: Number(typeForm.recoveryHours || 4)
        })
      });
      setWarnings(Array.isArray(out.warnings) ? out.warnings : []);
      setData(out);
      const form = {
        businessType: out.businessType || "",
        deliveryFeeRm: String(out.deliveryFeeRm ?? 0),
        recoveryHours: String(out.recoveryHours ?? 4)
      };
      setTypeForm(form); setTypeSaved(form);
      setNote(s.saved);
    });
  }

  function saveProduct() {
    if (!productForm) return;
    return run("product", async () => {
      const body = {
        name: productForm.name, sku: productForm.sku,
        priceRm: Number(productForm.priceRm || 0),
        stockQty: productForm.stockQty.trim() === "" ? null : Number(productForm.stockQty),
        description: productForm.description,
        deliveryAvailable: productForm.deliveryAvailable,
        pickupAvailable: productForm.pickupAvailable,
        active: productForm.active
      };
      await api("/api/catalog/" + company + "/products" + (productForm.id ? "/" + productForm.id : ""), {
        method: "POST", body: JSON.stringify(body)
      });
      setProductForm(null);
      await load();
    });
  }

  function confirmCart(cart: any) {
    return run("confirm-" + cart.id, async () => {
      await api("/api/catalog/" + company + "/carts/" + cart.id + "/confirm", {
        method: "POST",
        body: JSON.stringify({ kind: confirmKind[String(cart.id)] || "FULL" })
      });
      await load();
    });
  }

  function cancelCart(cart: any) {
    return run("cancel-" + cart.id, async () => {
      await api("/api/catalog/" + company + "/carts/" + cart.id + "/cancel", { method: "POST" });
      await load();
    });
  }

  if (loading && !data) {
    return <div className="mx-auto max-w-6xl"><SkeletonCards count={3} gridClassName="grid gap-5" /></div>;
  }

  const typeDesc: Record<string, string> = {
    SERVICE: s.serviceDesc, RETAIL: s.retailDesc, HYBRID: s.hybridDesc
  };

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="font-display text-3xl text-ivory">{s.title}</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">{s.intro}</p>
      </div>
      {error && <p className="rounded-lg border border-red-500/40 bg-red-950/40 p-3 text-sm text-red-200">{error}</p>}
      {note && <p className="rounded-lg border border-emerald-500/40 bg-emerald-950/40 p-3 text-sm text-emerald-100">{note}</p>}
      {warnings.map((code) => (
        <p key={code} className="rounded-lg border border-amber-500/40 bg-amber-950/40 p-3 text-sm text-amber-100">
          {s.warnings[code] || code}
        </p>
      ))}
      {data && !canManage && (
        <p className="rounded-lg border border-slate-600 bg-slate-900/60 p-3 text-sm text-slate-300">{s.ownerOnly}</p>
      )}

      <section className={cardCls}>
        <h2 className="font-display text-xl text-ivory">{s.typeTitle}</h2>
        <p className="mt-1 text-sm text-slate-400">{s.typeNote}</p>
        {!businessType && <p className="mt-2 text-sm text-amber-200">{s.notChosen}</p>}
        {suggestion.suggestedType && (
          <div className="mt-3 rounded-[16px] border border-slate-700 bg-[#0d1424] p-4 text-sm text-slate-200">
            <p>
              <span className="font-semibold text-ivory">{s.suggestion}: </span>
              {typeLabel(suggestion.suggestedType, lang)}
              {" · "}
              {suggestion.confidence === "high" ? s.confidenceHigh
                : suggestion.confidence === "medium" ? s.confidenceMedium : s.confidenceLow}
            </p>
            <p className="mt-1 text-xs text-slate-400">
              {s.evidence}: {evidence.activeServices ?? 0} {s.services} ({evidence.servicesWithDuration ?? 0} {s.withDuration})
              {" · "}{evidence.activeProducts ?? 0} {s.products} ({(evidence.productsWithSku ?? 0) + (evidence.productsWithStock ?? 0)} {s.withSkuStock})
              {" · "}{s.knowledgeSignals} {evidence.knowledgeServiceSignals ?? 0}/{evidence.knowledgeRetailSignals ?? 0}
            </p>
            {canManage && suggestion.suggestedType !== typeForm.businessType && (
              <button type="button" className={ghostBtn + " mt-2"}
                onClick={() => setTypeForm({ ...typeForm, businessType: suggestion.suggestedType })}>
                {s.useSuggestion}
              </button>
            )}
          </div>
        )}
        <div className="mt-4 grid gap-3 sm:grid-cols-3">
          {BUSINESS_TYPES.map((type) => (
            <button key={type} type="button" disabled={!canManage}
              onClick={() => setTypeForm({ ...typeForm, businessType: type })}
              className={"rounded-[16px] border p-4 text-left disabled:opacity-60 "
                + (typeForm.businessType === type
                  ? "border-[rgba(216,180,106,.7)] bg-[#1a1608]"
                  : "border-slate-700 bg-[#0d1424] " + hoverSlate)}>
              <span className="font-semibold text-ivory">{typeLabel(type, lang)}</span>
              <span className="mt-1 block text-sm text-slate-400">{typeDesc[type]}</span>
            </button>
          ))}
        </div>
        {showShop ? (
        <div className="mt-4 grid gap-3 sm:grid-cols-2">
          <label className="text-sm text-slate-300">{s.deliveryFee}
            <input className={inputCls + " mt-1"} type="number" min="0" step="0.01"
              disabled={!canManage} value={typeForm.deliveryFeeRm}
              onChange={(e) => setTypeForm({ ...typeForm, deliveryFeeRm: e.target.value })} /></label>
          <label className="text-sm text-slate-300">{s.recoveryHours}
            <input className={inputCls + " mt-1"} type="number" min="1" max="72"
              disabled={!canManage} value={typeForm.recoveryHours}
              onChange={(e) => setTypeForm({ ...typeForm, recoveryHours: e.target.value })} /></label>
        </div>
        ) : previewType === "SERVICE" ? (
          <p className="mt-4 rounded-lg border border-slate-700 bg-[#0d1424] p-3 text-sm text-slate-300">{s.hiddenService}</p>
        ) : null}
        {previewType === "RETAIL" && (
          <p className="mt-4 rounded-lg border border-slate-700 bg-[#0d1424] p-3 text-sm text-slate-300">{s.hiddenRetail}</p>
        )}
        <div className="mt-4 flex flex-wrap items-center gap-3">
          <button type="button" className={goldBtn}
            disabled={submitDisabled({
              busy: busy === "type", dirty: isDirty(typeSaved, typeForm),
              valid: !!typeForm.businessType && canManage
            })}
            onClick={saveType}>{s.saveType}</button>
          <div className="text-sm text-slate-300">
            <span className="text-slate-500">{s.menuPreview}: </span>
            {typeForm.businessType && typeForm.businessType !== businessType && (
              <span className="mr-2 text-xs text-amber-200">{s.previewOnly}</span>
            )}
            {menuOptions(previewType).map((option) => (
              <span key={option} className="mr-2 rounded-full border border-slate-600 px-3 py-1 text-xs">
                {option === "book" ? s.book : option === "shop" ? s.shop : s.team}
              </span>
            ))}
          </div>
        </div>
      </section>

      {showService && (
      <section className={cardCls}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-display text-xl text-ivory">{s.serviceMenu}</h2>
          {onNavigate && (
            <button type="button" className={ghostBtn} onClick={() => onNavigate("calendar")}>
              {s.serviceMenu} →
            </button>
          )}
        </div>
        <p className="mt-1 text-sm text-slate-400">{s.serviceMenuNote}</p>
        {(data?.services || []).length === 0
          ? <p className="mt-3 text-sm text-slate-400">{s.noServices}</p>
          : (
            <ul className="mt-3 divide-y divide-slate-800">
              {(data.services || []).map((row: any) => (
                <li key={row.id} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
                  <span className="text-slate-100">{row.name}
                    {!row.active && <span className="ml-2 text-xs text-slate-500">({s.inactive})</span>}
                  </span>
                  <span className="text-slate-400">
                    {row.durationMinutes} {s.minutes} · {row.priceRm == null ? s.priceNotSet : rm(row.priceRm)}
                  </span>
                </li>
              ))}
            </ul>
          )}
      </section>
      )}

      {showShop && (
      <section className={cardCls}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-display text-xl text-ivory">{s.productsTitle}</h2>
          {canManage && !productForm && (
            <button type="button" className={goldBtn} onClick={() => setProductForm({ ...emptyProduct })}>
              {s.addProduct}
            </button>
          )}
        </div>
        <p className="mt-1 text-sm text-slate-400">{s.productsNote}</p>
        {productForm && (
          <div className="mt-4 grid gap-3 rounded-[16px] border border-slate-700 bg-[#0d1424] p-4 sm:grid-cols-2">
            <label className="text-sm text-slate-300">{s.name}
              <input className={inputCls + " mt-1"} value={productForm.name}
                onChange={(e) => setProductForm({ ...productForm, name: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{s.sku}
              <input className={inputCls + " mt-1"} value={productForm.sku}
                onChange={(e) => setProductForm({ ...productForm, sku: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{s.price}
              <input className={inputCls + " mt-1"} type="number" min="0" step="0.01" value={productForm.priceRm}
                onChange={(e) => setProductForm({ ...productForm, priceRm: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{s.stock}
              <input className={inputCls + " mt-1"} type="number" min="0" step="1" value={productForm.stockQty}
                onChange={(e) => setProductForm({ ...productForm, stockQty: e.target.value })} /></label>
            <label className="text-sm text-slate-300 sm:col-span-2">{s.description}
              <input className={inputCls + " mt-1"} value={productForm.description}
                onChange={(e) => setProductForm({ ...productForm, description: e.target.value })} /></label>
            <div className="flex flex-wrap gap-4 text-sm text-slate-200 sm:col-span-2">
              <label className="flex items-center gap-2">
                <input type="checkbox" checked={productForm.deliveryAvailable}
                  onChange={(e) => setProductForm({ ...productForm, deliveryAvailable: e.target.checked })} />
                {s.delivery}</label>
              <label className="flex items-center gap-2">
                <input type="checkbox" checked={productForm.pickupAvailable}
                  onChange={(e) => setProductForm({ ...productForm, pickupAvailable: e.target.checked })} />
                {s.pickup}</label>
              <label className="flex items-center gap-2">
                <input type="checkbox" checked={productForm.active}
                  onChange={(e) => setProductForm({ ...productForm, active: e.target.checked })} />
                {s.active}</label>
            </div>
            <div className="flex gap-2 sm:col-span-2">
              <button type="button" className={goldBtn}
                disabled={submitDisabled({
                  busy: busy === "product", dirty: true,
                  valid: !!productForm.name.trim() && productForm.priceRm !== ""
                    && (productForm.deliveryAvailable || productForm.pickupAvailable)
                })}
                onClick={saveProduct}>{s.saveProduct}</button>
              <button type="button" className={ghostBtn} onClick={() => setProductForm(null)}>{s.cancel}</button>
            </div>
          </div>
        )}
        {(data?.products || []).length === 0
          ? <p className="mt-3 text-sm text-slate-400">{s.noProducts}</p>
          : (
            <ul className="mt-3 divide-y divide-slate-800">
              {(data.products || []).map((row: any) => (
                <li key={row.id} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
                  <span className="text-slate-100">{row.name}
                    {row.sku && <span className="ml-2 text-xs text-slate-500">{row.sku}</span>}
                    {!row.active && <span className="ml-2 text-xs text-slate-500">({s.inactive})</span>}
                    <span className="block text-xs text-slate-500">
                      {row.deliveryAvailable ? s.delivery : ""}{row.deliveryAvailable && row.pickupAvailable ? " · " : ""}
                      {row.pickupAvailable ? s.pickup : ""}
                    </span>
                  </span>
                  <span className="flex items-center gap-3 text-slate-400">
                    <span>{rm(row.priceRm)} · {row.stockQty == null ? s.stockNotTracked
                      : row.stockQty <= 0 ? s.outOfStock : "stock " + row.stockQty}</span>
                    {canManage && (
                      <button type="button" className={ghostBtn} onClick={() => setProductForm({
                        id: row.id, name: row.name || "", sku: row.sku || "",
                        priceRm: String(row.priceRm ?? ""), stockQty: row.stockQty == null ? "" : String(row.stockQty),
                        description: row.description || "",
                        deliveryAvailable: row.deliveryAvailable !== false,
                        pickupAvailable: row.pickupAvailable !== false,
                        active: row.active !== false
                      })}>{s.editProduct}</button>
                    )}
                  </span>
                </li>
              ))}
            </ul>
          )}
        {(data?.knowledgePriceLines || []).length > 0 && (
          <div className="mt-4 rounded-[16px] border border-slate-700 bg-[#0d1424] p-4">
            <p className="text-sm font-semibold text-ivory">{s.knowledgePrices}</p>
            <p className="mt-1 text-xs text-slate-400">{s.knowledgePricesNote}</p>
            <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-slate-300">
              {data.knowledgePriceLines.map((line: string, i: number) => <li key={i}>{line}</li>)}
            </ul>
          </div>
        )}
      </section>
      )}

      <section className={cardCls}>
        <h2 className="font-display text-xl text-ivory">{s.paymentTitle}</h2>
        <p className="mt-2 text-sm text-slate-200">
          {data?.paymentMethods?.stripeConfigured ? s.stripeReady : s.stripeNotSetUp}
        </p>
        <p className="mt-1 text-sm text-slate-400">{s.fpxNote}</p>
        <p className="mt-1 text-sm text-slate-400">{s.duitNowNote}</p>
        {onNavigate && (
          <button type="button" className={ghostBtn + " mt-3"} onClick={() => onNavigate("payments")}>
            {s.paymentTitle} →
          </button>
        )}
      </section>

      {(showShop || hasCarts) && (
      <section className={cardCls}>
        <h2 className="font-display text-xl text-ivory">{s.orders}</h2>
        {(data?.carts || []).length === 0
          ? <p className="mt-3 text-sm text-slate-400">{s.noOrders}</p>
          : (
            <div className="mt-3 space-y-3">
              {(data.carts || []).map((cart: any) => (
                <article key={cart.id} className="rounded-[16px] border border-slate-700 bg-[#0d1424] p-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <p className="text-sm font-semibold text-ivory">
                      #{cart.id} {cart.customerName || cart.waUser || ""}
                      {cart.bookingId && <span className="ml-2 text-xs text-amber-200">{s.bookingAddon} #{cart.bookingId}</span>}
                    </p>
                    <span className="rounded-full border border-slate-600 px-3 py-1 text-xs text-slate-200">
                      {s.status[cart.status] || cart.status}
                      {cart.paymentStatus ? " · " + cart.paymentStatus : ""}
                    </span>
                  </div>
                  <ul className="mt-2 space-y-1 text-sm text-slate-300">
                    {(cart.items || []).map((item: any) => (
                      <li key={item.id}>{item.name} x{item.quantity} — {rm(item.lineTotalRm)}</li>
                    ))}
                  </ul>
                  <p className="mt-2 text-sm text-slate-400">
                    {cart.fulfilment ? (cart.fulfilment === "DELIVERY" ? s.delivery : s.pickup) : ""}
                    {cart.deliveryAddress ? " · " + cart.deliveryAddress : ""}
                    {" · "}{rm(cart.totalRm ?? cart.subtotalRm)}
                    {cart.updatedAt ? " · " + when(cart.updatedAt) : ""}
                  </p>
                  {cart.methodFallbackNote && (
                    <p className="mt-1 text-xs text-amber-200">{cart.methodFallbackNote}</p>
                  )}
                  {cart.recoveryMessage && (
                    <div className="mt-3 rounded border border-slate-700 bg-slate-900/70 p-3">
                      <p className="text-xs font-semibold text-slate-300">{s.recovery}</p>
                      <p className="mt-1 text-sm text-slate-200">{cart.recoveryMessage}</p>
                      <p className="mt-1 text-xs text-slate-500">{s.recoveryNote}</p>
                    </div>
                  )}
                  <div className="mt-3 flex flex-wrap items-center gap-2">
                    {cart.status === "PENDING_OWNER_CONFIRM" && canManage && (
                      <>
                        <select className="rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                          value={confirmKind[String(cart.id)] || "FULL"}
                          onChange={(e) => setConfirmKind({ ...confirmKind, [String(cart.id)]: e.target.value })}>
                          <option value="FULL">{s.confirmFull} {rm(cart.totalRm)}</option>
                          <option value="DEPOSIT">{s.confirmDeposit} {data.depositPercent || 30}%</option>
                        </select>
                        <button type="button" className={goldBtn}
                          disabled={busy === "confirm-" + cart.id}
                          onClick={() => confirmCart(cart)}>{s.confirmOrder}</button>
                      </>
                    )}
                    {cart.checkoutUrl && (
                      <button type="button" className={ghostBtn} onClick={() => {
                        navigator.clipboard?.writeText(cart.checkoutUrl);
                        setCopied(String(cart.id));
                      }}>{copied === String(cart.id) ? s.copied : s.copyLink}</button>
                    )}
                    {cart.status !== "PAYMENT_LINK_SENT" && cart.status !== "CANCELLED" && (
                      <button type="button" className={ghostBtn}
                        disabled={busy === "cancel-" + cart.id}
                        onClick={() => cancelCart(cart)}>{s.cancelOrder}</button>
                    )}
                  </div>
                  {!canShop(businessType) && cart.status === "PENDING_OWNER_CONFIRM" && (
                    <p className="mt-2 text-xs text-amber-200">{s.warnings.openCartsKept}</p>
                  )}
                </article>
              ))}
            </div>
          )}
      </section>
      )}
    </div>
  );
}
