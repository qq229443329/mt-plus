/**
 * AC-F55-1 维护轮快捷入口（63 节点）；全量 19 场景请用 ui-accept.mjs。
 */
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawn } from 'node:child_process';

const __dir = dirname(fileURLToPath(import.meta.url));
const child = spawn(process.execPath, [join(__dir, 'ui-accept.mjs'), 'AC-F55-1'], {
  stdio: 'inherit',
  env: process.env,
});
child.on('exit', (code) => process.exit(code ?? 1));