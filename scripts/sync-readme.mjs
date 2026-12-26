// README.md'yi rehberin İngilizce "Setting up with Expo" sayfasından üretir. README'yi elle değiştirmeyin.
// Kullanım: node scripts/sync-readme.mjs [rehber adresi]
import { writeFileSync } from "node:fs";

const SITE = "https://developers.pollido.com";
const base = process.argv[2] ?? SITE;

const res = await fetch(`${base}/llms-en.txt`);
if (!res.ok) throw new Error(`Rehber okunamadı: ${res.status}`);
const guide = await res.text();

const page = guide.split("\n### Setting up with Expo\n")[1]?.split(/\n### /)[0];
if (!page) throw new Error('Rehberde "Setting up with Expo" sayfası bulunamadı');

const body = page
  .trim()
  .replace(/^http\S+\n+/, "") // sayfanın kendi adresi
  .replaceAll(base, SITE)
  .replace(/^#### /gm, "## ")
  .replace(/^(\d+)\. \*\*(.+?)\*\* /gm, "**$1. $2**\n\n"); // adım başlığı kendi satırında

writeFileSync(new URL("../README.md", import.meta.url), `# Pollido Expo SDK\n\n${body}\n`);
console.log("README.md güncellendi");
