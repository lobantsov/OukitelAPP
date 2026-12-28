// PreToolUse: не дає Claude правити секрети, lock-файли та закомічені міграції.
// Бачить лише інструменти для правки файлів, а не команди в терміналі.
import { execFileSync } from "node:child_process";
import path from "node:path";

const LOCK_FILES = new Set(["package-lock.json", "npm-shrinkwrap.json", "yarn.lock", "pnpm-lock.yaml", "bun.lock"]);
const ENV_TEMPLATE = /^\.env\.(.+\.)?(example|sample|template)$/;
const MIGRATION = /\/migrations\/[^/]+\/migration\.sql$/i;

/** Порівнює шляхи без регістру: у Windows і macOS `Migration.sql` і `migration.sql` це той самий файл. */
function isCommitted(file) {
  const git = (...args) =>
    execFileSync("git", ["-C", path.dirname(file), ...args], {
      encoding: "utf8",
      stdio: ["ignore", "pipe", "ignore"],
      maxBuffer: 256 * 1024 * 1024,
    });
  try {
    const wanted = (git("rev-parse", "--show-prefix").replace(/\r?\n$/, "") + path.basename(file)).toLowerCase();
    return git("ls-tree", "-r", "-z", "--name-only", "--full-tree", "HEAD")
      .split("\0")
      .some((name) => name.toLowerCase() === wanted);
  } catch {
    // Файлу немає в останньому коміті, або це не git-репозиторій.
    return false;
  }
}

function reasonToBlock(file) {
  const name = path.basename(file).toLowerCase();
  if ((name === ".env" || name.startsWith(".env.")) && !ENV_TEMPLATE.test(name)) {
    return `${name} містить секрети. Не змінюй його: скажи користувачу, який рядок додати, і онови .env.example.`;
  }
  if (LOCK_FILES.has(name)) {
    return `${name} змінює лише менеджер пакетів. Додай, онови чи прибери пакет його командою.`;
  }
  if (MIGRATION.test(file.split(path.sep).join("/")) && isCommitted(file)) {
    return "Ця міграція вже закомічена, і її могли застосувати. Створи нову. Якщо треба змінити саме цю, спитай користувача.";
  }
  return null;
}

let raw = "";
for await (const chunk of process.stdin) raw += chunk;
const { cwd = process.cwd(), tool_input: input = {} } = JSON.parse(raw);
const target = input.file_path ?? input.notebook_path;
const reason = target ? reasonToBlock(path.resolve(cwd, target)) : null;
if (reason) {
  console.error(reason);
  process.exitCode = 2;
}
