import type { Lang } from "./types";

export const industries: { id: string; en: string; ms: string; zh: string }[] = [
  { id: "beauty", en: "Beauty & Wellness", ms: "Kecantikan & kesejahteraan", zh: "美容与健康" },
  { id: "fnb", en: "F&B / Restaurant", ms: "F&B / Restoran", zh: "餐饮" },
  { id: "healthcare", en: "Healthcare / Dental", ms: "Penjagaan kesihatan / Pergigian", zh: "医疗 / 牙科" },
  { id: "education", en: "Education / Tuition", ms: "Pendidikan / Tuisyen", zh: "教育 / 补习" },
  { id: "realestate", en: "Real Estate", ms: "Hartanah", zh: "房地产" },
  { id: "ecommerce", en: "E-commerce", ms: "E-dagang", zh: "电商" },
  { id: "automotive", en: "Automotive", ms: "Automotif", zh: "汽车" },
  { id: "professional", en: "Professional Services", ms: "Perkhidmatan profesional", zh: "专业服务" },
  { id: "law", en: "Law / Legal", ms: "Undang-undang / Guaman", zh: "法律" },
  { id: "technology", en: "Technology", ms: "Teknologi", zh: "科技" },
  { id: "advertising", en: "Advertising / Marketing", ms: "Pengiklanan / Pemasaran", zh: "广告 / 营销" },
  { id: "other", en: "Other", ms: "Lain-lain", zh: "其他" }
];

export function industryLabel(id: string, lang: Lang) {
  const row = industries.find((item) => item.id === id);
  if (!row) return "";
  if (lang === "ms") return row.ms;
  if (lang === "zh") return row.zh;
  return row.en;
}
