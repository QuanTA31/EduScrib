// Copies the Tesseract.js worker and WASM core into public/ocr so OCR scripts are served from our own origin
// (CSP script-src 'self'). Language data (.traineddata) is still fetched from the default CDN at runtime.
import { copyFileSync, existsSync, mkdirSync, readdirSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const target = join(root, 'public', 'ocr')
const worker = join(root, 'node_modules', 'tesseract.js', 'dist', 'worker.min.js')
const coreDir = join(root, 'node_modules', 'tesseract.js-core')

if (!existsSync(worker) || !existsSync(coreDir)) {
  console.error('tesseract.js is not installed: run "npm install" first')
  process.exit(1)
}

mkdirSync(target, { recursive: true })
copyFileSync(worker, join(target, 'worker.min.js'))
// getCore loads one of the *.wasm.js variants (plain / lstm / simd / relaxedsimd) depending on the browser
const cores = readdirSync(coreDir).filter((name) => /^tesseract-core.*\.wasm\.js$/.test(name))
cores.forEach((name) => copyFileSync(join(coreDir, name), join(target, name)))
console.log(`OCR assets copied to public/ocr (${cores.length + 1} files)`)
