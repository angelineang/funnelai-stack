import type { Lang } from "./types";

const en = {
  title: "Wallet",
  sub: "Stamp cards customers can save to Apple Wallet or Google Wallet.",
  token: "Wallet token secret",
  tokenAuto: "Auto-generated and stored encrypted. Nothing to paste.",
  set: "Set",
  notSet: "Not set",
  sourceEnv: "from env",
  sourceDb: "saved here (encrypted)",
  sourceNone: "missing",
  apple: "Apple Wallet",
  google: "Google Wallet",
  passTypeId: "Pass Type ID (pass.…)",
  teamId: "Team ID (10 chars)",
  orgName: "Organization name on pass",
  certP12: "Pass Type ID certificate (.p12 file)",
  certPassword: ".p12 password",
  wwdr: "WWDR intermediate certificate (.cer / .pem file)",
  apnsKeyId: "APNs Key ID",
  apnsP8: "APNs auth key (.p8 file)",
  issuerId: "Google Issuer ID (numeric)",
  issuerIdInvalid: "Google Issuer ID must be numbers only — leave blank to keep the saved value.",
  googleJson: "Google service account JSON file",
  upload: "Choose file",
  pasteOrUpload: "Upload the file, or paste its contents",
  keepExisting: "Leave blank to keep the saved value",
  save: "Save wallet setup",
  saved: "Wallet setup saved (encrypted).",
  test: "Test config",
  testing: "Testing…",
  clear: "Clear saved",
  steps: "Setup steps",
  openLink: "Open",
  encryptionMissing: "Wallet setup cannot be saved yet. Open Advanced for details.",
  fileChosen: "File ready to save",
  ready: "Connected",
  notReady: "Not connected yet",
  googleSetup: "Google Wallet",
  appleSetup: "Apple Wallet",
  saveGoogle: "Save",
  saveApple: "Save",
  testGoogle: "Test connection",
  testApple: "Test connection",
  independent: "Google and Apple are separate: changing one never changes the other.",
  advanced: "Advanced",
  testPassed: "Test passed",
  testFailed: "Test failed — open Advanced for details",
  connectedNote: "Customers can add their stamp card to this Wallet.",
  notConnectedNote: "Not ready yet. Open Advanced to finish setup."
};

export type WalletSetupCopy = typeof en;

const ms: WalletSetupCopy = {
  ...en,
  title: "Tetapan Wallet (admin)",
  sub: "Kad setem yang pelanggan boleh simpan ke Apple Wallet atau Google Wallet.",
  token: "Rahsia token Wallet",
  tokenAuto: "Dijana automatik dan disimpan disulitkan. Tiada apa perlu ditampal.",
  set: "Diset",
  notSet: "Belum diset",
  sourceEnv: "dari env",
  sourceDb: "disimpan di sini (disulitkan)",
  sourceNone: "tiada",
  passTypeId: "Pass Type ID (pass.…)",
  teamId: "Team ID (10 aksara)",
  orgName: "Nama organisasi pada pas",
  certP12: "Sijil Pass Type ID (fail .p12)",
  certPassword: "Kata laluan .p12",
  wwdr: "Sijil perantaraan WWDR (fail .cer / .pem)",
  apnsKeyId: "APNs Key ID",
  apnsP8: "Kunci auth APNs (fail .p8)",
  issuerId: "Google Issuer ID (nombor)",
  issuerIdInvalid: "Google Issuer ID mesti nombor sahaja — biarkan kosong untuk kekalkan nilai disimpan.",
  googleJson: "Fail JSON akaun perkhidmatan Google",
  upload: "Pilih fail",
  pasteOrUpload: "Muat naik fail, atau tampal kandungannya",
  keepExisting: "Biarkan kosong untuk kekalkan nilai disimpan",
  save: "Simpan tetapan Wallet",
  saved: "Tetapan Wallet disimpan (disulitkan).",
  test: "Uji konfigurasi",
  testing: "Menguji…",
  clear: "Padam disimpan",
  steps: "Langkah tetapan",
  openLink: "Buka",
  encryptionMissing: "Tetapan Wallet belum boleh disimpan. Buka Lanjutan untuk butiran.",
  fileChosen: "Fail sedia disimpan",
  ready: "Disambungkan",
  notReady: "Belum disambungkan",
  googleSetup: "Tetapan Google Wallet",
  appleSetup: "Tetapan Apple Wallet",
  saveGoogle: "Simpan tetapan Google Wallet",
  saveApple: "Simpan tetapan Apple Wallet",
  testGoogle: "Uji konfigurasi Google",
  testApple: "Uji konfigurasi Apple",
  independent: "Google dan Apple berasingan: mengubah satu tidak mengubah yang lain.",
  advanced: "Lanjutan",
  testPassed: "Ujian lulus",
  testFailed: "Ujian gagal — buka Lanjutan untuk butiran",
  connectedNote: "Pelanggan boleh tambah kad setem ke Wallet ini.",
  notConnectedNote: "Belum sedia. Buka Lanjutan untuk selesaikan tetapan."
};

const zh: WalletSetupCopy = {
  ...en,
  title: "Wallet 设置（管理员）",
  sub: "顾客可以把集点卡保存到 Apple Wallet 或 Google Wallet。",
  token: "Wallet 令牌密钥",
  tokenAuto: "自动生成并加密存储，无需粘贴。",
  set: "已设置",
  notSet: "未设置",
  sourceEnv: "来自 env",
  sourceDb: "在此保存（加密）",
  sourceNone: "缺失",
  passTypeId: "Pass Type ID（pass.…）",
  teamId: "Team ID（10 位）",
  orgName: "卡上组织名称",
  certP12: "Pass Type ID 证书（.p12 文件）",
  certPassword: ".p12 密码",
  wwdr: "WWDR 中间证书（.cer / .pem 文件）",
  apnsKeyId: "APNs Key ID",
  apnsP8: "APNs 授权密钥（.p8 文件）",
  issuerId: "Google Issuer ID（数字）",
  issuerIdInvalid: "Google Issuer ID 只能是数字——留空保留已保存的值。",
  googleJson: "Google 服务账户 JSON 文件",
  upload: "选择文件",
  pasteOrUpload: "上传文件，或粘贴其内容",
  keepExisting: "留空保留已保存的值",
  save: "保存 Wallet 设置",
  saved: "Wallet 设置已保存（加密）。",
  test: "测试配置",
  testing: "测试中…",
  clear: "清除已保存",
  steps: "设置步骤",
  openLink: "打开",
  encryptionMissing: "Wallet 设置尚无法保存。打开高级查看详情。",
  fileChosen: "文件已准备保存",
  ready: "已连接",
  notReady: "尚未连接",
  googleSetup: "Google Wallet 设置",
  appleSetup: "Apple Wallet 设置",
  saveGoogle: "保存 Google Wallet 设置",
  saveApple: "保存 Apple Wallet 设置",
  testGoogle: "测试 Google 配置",
  testApple: "测试 Apple 配置",
  independent: "Google 与 Apple 相互独立：更改其中一个不会改变另一个。",
  advanced: "高级",
  testPassed: "测试通过",
  testFailed: "测试失败——打开高级查看详情",
  connectedNote: "顾客可以把集点卡加入此 Wallet。",
  notConnectedNote: "尚未就绪。打开高级完成设置。"
};

export function walletSetupCopy(lang: Lang): WalletSetupCopy {
  return lang === "ms" ? ms : lang === "zh" ? zh : en;
}

export function sourceLabel(copy: WalletSetupCopy, source: string): string {
  if (source === "env") return copy.sourceEnv;
  if (source === "db") return copy.sourceDb;
  return copy.sourceNone;
}

/** Read a chosen file as base64 (no data: prefix) for the admin API. */
export function fileToBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = String(reader.result || "");
      const comma = result.indexOf(",");
      resolve(comma >= 0 ? result.slice(comma + 1) : result);
    };
    reader.onerror = () => reject(new Error("Could not read that file."));
    reader.readAsDataURL(file);
  });
}

/** Google Issuer IDs are long numeric strings; blank means keep saved. */
export function isValidGoogleIssuerId(value: string): boolean {
  const v = String(value || "").trim();
  return v === "" || /^[0-9]{10,}$/.test(v);
}

/** Strip anything non-numeric (also defeats username autofill). */
export function sanitizeGoogleIssuerId(value: string): string {
  return String(value || "").replace(/[^0-9]/g, "");
}
