import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const frontend = join(root, 'frontend');
const output = join(root, 'target', 'baseline');
const windows = process.platform === 'win32';
const env = Object.fromEntries(Object.entries(process.env).filter(([name]) =>
  !/^(SPRING_|DEEPSEEK_)/i.test(name)));
env.SPRING_PROFILES_ACTIVE = 'offline';

function run(program, args, { cwd = root, capture = false } = {}) {
  const batch = windows && program.endsWith('.cmd');
  const command = batch ? process.env.ComSpec ?? 'cmd.exe' : program;
  const parameters = batch ? ['/d', '/c', program, ...args] : args;
  const result = spawnSync(command, parameters, {
    cwd, env, encoding: 'utf8', stdio: capture ? ['ignore', 'pipe', 'inherit'] : 'inherit',
  });
  if (result.error) throw result.error;
  if (result.status !== 0) {
    if (result.stdout) process.stderr.write(result.stdout);
    throw new Error(`${program} ${args.join(' ')} failed (${result.status ?? result.signal})`);
  }
  return result.stdout ?? '';
}

function requireVersion(label, actual, expected) {
  if (actual !== expected) throw new Error(`${label} must be ${expected}; found ${actual ?? 'unknown'}`);
}

function digest(file) {
  return createHash('sha256').update(readFileSync(join(root, file))).digest('hex');
}

function sourceFingerprint() {
  const files = run('git', ['ls-files', '-z', '--cached', '--others', '--exclude-standard', '--deduplicate'],
    { capture: true }).split('\0').filter(Boolean).sort();
  const removed = new Set(run('git', ['ls-files', '-z', '--deleted'], { capture: true }).split('\0'));
  const hash = createHash('sha256');
  for (const file of files) {
    hash.update(file + '\0' + (removed.has(file) ? 'deleted' : digest(file)) + '\n');
  }
  return hash.digest('hex');
}

function outputPaths(folder) {
  const directory = join(root, folder);
  return readdirSync(directory, { recursive: true, withFileTypes: true })
    .filter(entry => entry.isFile())
    .map(entry => relative(root, join(entry.parentPath, entry.name)).split(sep).join('/'));
}

const npm = windows ? 'npm.cmd' : 'npm';
const maven = windows ? '.\\mvnw.cmd' : 'sh';
const mavenPrefix = windows ? [] : ['./mvnw'];
const nodeVersion = readFileSync(join(root, '.node-version'), 'utf8').trim();
const javaVersion = readFileSync(join(root, '.java-version'), 'utf8').trim();
const npmVersion = JSON.parse(readFileSync(join(frontend, 'package.json'), 'utf8')).packageManager.split('@')[1];
requireVersion('Node', process.versions.node, nodeVersion);
requireVersion('npm', run(npm, ['--version'], { capture: true }).trim(), npmVersion);
const mavenInfo = run(maven, [...mavenPrefix, '-v'], { capture: true }).replace(/\u001b\[[0-9;]*m/g, '');
requireVersion('Maven Java', mavenInfo.match(/Java version: ([^,\s]+)/)?.[1], javaVersion);
const mavenVersion = mavenInfo.match(/Apache Maven ([^\s]+)/)?.[1];
const commit = run('git', ['rev-parse', 'HEAD'], { capture: true }).trim();
const dirty = Boolean(run('git', ['--no-optional-locks', 'status', '--porcelain', '--untracked-files=normal'],
  { capture: true }).trim());
const sourceSha256 = sourceFingerprint();

run(maven, [...mavenPrefix, '-B', '-ntp', 'clean', 'verify']);
mkdirSync(output, { recursive: true });
run(npm, ['ci', '--no-audit', '--no-fund'], { cwd: frontend });
const testOutput = run(npm, ['--silent', 'test'], { cwd: frontend, capture: true });
process.stdout.write(testOutput);
writeFileSync(join(output, 'frontend-tests.tap'), testOutput);
run(npm, ['run', 'build'], { cwd: frontend });
if (env.BASELINE_INSTALL_BROWSER === '1') {
  run(npm, ['exec', '--', 'playwright', 'install', '--with-deps', 'chromium'], { cwd: frontend });
}
run(npm, ['run', 'test:e2e'], { cwd: frontend });

if (sourceSha256 !== sourceFingerprint()) throw new Error('Build inputs changed during verification');
const jars = readdirSync(join(root, 'target')).filter(name => name.endsWith('.jar'));
if (jars.length !== 1) throw new Error('Expected exactly one backend JAR');
const artifacts = [
  `target/${jars[0]}`, ...outputPaths('frontend/dist'),
  ...outputPaths('target/surefire-reports').filter(file => file.endsWith('.xml')),
  'frontend/test-results/e2e.xml', 'target/baseline/frontend-tests.tap',
].sort();
writeFileSync(join(output, 'SHA256SUMS'), artifacts.map(file => `${digest(file)}  ${file}\n`).join(''));
writeFileSync(join(output, 'build.json'), JSON.stringify({
  commit, dirty, sourceSha256, java: javaVersion, maven: mavenVersion,
  node: nodeVersion, npm: npmVersion, platform: process.platform,
}, null, 2) + '\n');
process.stdout.write('Baseline verified. See target/baseline for provenance and artifact checksums.\n');
