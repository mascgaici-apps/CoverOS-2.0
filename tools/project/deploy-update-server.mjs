import fs from 'node:fs';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { verifyRelease } from './release.mjs';

function required(name) {
  const value = process.env[name]?.trim();
  if (!value) throw new Error(`Missing required deployment setting: ${name}`);
  return value;
}
function shellQuote(value) { return "'" + value.replace(/'/g, "'\\''") + "'"; }
function sftpQuote(value) {
  if (/[\r\n]/.test(value)) throw new Error('Newlines are not allowed in SFTP paths');
  return '"' + value.replace(/\\/g, '\\\\').replace(/"/g, '\\"') + '"';
}
function run(command, args, input) {
  const result = spawnSync(command, args, { input, encoding: 'utf8', maxBuffer: 2 * 1024 * 1024 });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`${command} failed (${result.status}): ${(result.stderr || result.stdout || '').trim()}`);
  return result.stdout.trim();
}
async function deploy() {
  const versionCode = process.argv[2];
  if (!/^\\d+$/.test(versionCode || '')) throw new Error('Usage: node deploy-update-server.mjs <versionCode>');
  const directory = path.resolve('dist/update-release', versionCode);
  const identity = await verifyRelease(directory);
  const catalogPath = path.join(directory, 'catalog.json');
  const catalog = JSON.parse(fs.readFileSync(catalogPath, 'utf8'));
  const apkName = catalog.apkPath.split('/').at(-1);
  const apkPath = path.join(directory, apkName);
  const host = required('UPDATE_SERVER_HOST');
  const user = required('UPDATE_SERVER_USER');
  const port = Number(required('UPDATE_SERVER_PORT'));
  const root = required('UPDATE_SERVER_ROOT').replace(/\\/$/, '');
  const keyFile = required('UPDATE_SERVER_SSH_KEY_FILE');
  const knownHosts = required('UPDATE_SERVER_KNOWN_HOSTS_FILE');
  if (!/^[A-Za-z0-9.-]+$/.test(host) || !/^[A-Za-z0-9._-]+$/.test(user) || !Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid SSH host, username or port');
  if (!root.startsWith('/') || root === '' || root === '/' || root.split('/').includes('..') || !/^\\/[A-Za-z0-9._/-]+$/.test(root)) throw new Error('UPDATE_SERVER_ROOT must be a safe absolute POSIX directory');
  if (!fs.statSync(keyFile).isFile() || !fs.statSync(knownHosts).isFile()) throw new Error('SSH key or pinned known_hosts file is missing');
  const target = `${user}@${host}`;
  const sshBase = ['-i', keyFile, '-p', String(port), '-o', 'IdentitiesOnly=yes', '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=yes', '-o', `UserKnownHostsFile=${knownHosts}`, '-o', 'ConnectTimeout=15'];
  const sftpBase = ['-i', keyFile, '-P', String(port), '-o', 'IdentitiesOnly=yes', '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=yes', '-o', `UserKnownHostsFile=${knownHosts}`, '-o', 'ConnectTimeout=15'];
  const ssh = command => run('ssh', [...sshBase, target, command]);
  const remoteVersionDir = `${root}/releases/${versionCode}`;
  const finalApk = `${remoteVersionDir}/${apkName}`;
  const tempApk = `${remoteVersionDir}/.${apkName}.upload-${process.env.GITHUB_RUN_ID || 'manual'}`;
  const tempCatalog = `${root}/.catalog.json.upload-${process.env.GITHUB_RUN_ID || 'manual'}`;
  const apkSha = catalog.sha256;
  const config = JSON.parse(fs.readFileSync('app-config.json', 'utf8'));
  const catalogUrl = config.update?.catalogUrl;
  if (typeof catalogUrl !== 'string' || !catalogUrl.startsWith('https://')) throw new Error('The app update catalog URL must be HTTPS');
  const previous = JSON.parse(run('curl', ['--fail', '--silent', '--show-error', '--max-time', '30', catalogUrl]));
  if (!Number.isSafeInteger(previous.versionCode) || previous.versionCode > catalog.versionCode) throw new Error('The live update server already advertises a newer version; refusing to roll it back');
  if (previous.versionCode === catalog.versionCode && previous.sha256 !== catalog.sha256) throw new Error('This versionCode is already published with a different APK; version numbers are immutable');
  const existing = ssh(`set -eu; mkdir -p -- ${shellQuote(remoteVersionDir)}; rm -f -- ${shellQuote(tempApk)} ${shellQuote(tempCatalog)}; if [ -f ${shellQuote(finalApk)} ]; then actual=$(sha256sum -- ${shellQuote(finalApk)} | awk '{print $1}'); [ "$actual" = ${shellQuote(apkSha)} ] || { echo 'Existing version APK hash differs' >&2; exit 1; }; echo EXISTING; else [ ! -e ${shellQuote(finalApk)} ] || { echo 'Existing APK path is not a regular file' >&2; exit 1; }; echo MISSING; fi`);
  if (existing.includes('MISSING')) {
    const batch = `put ${sftpQuote(apkPath)} ${sftpQuote(tempApk)}\n`;
    run('sftp', ['-b', '-', ...sftpBase, target], batch);
    ssh(`set -eu; test ! -e ${shellQuote(finalApk)}; mv -- ${shellQuote(tempApk)} ${shellQuote(finalApk)}`);
  }
  const remoteHash = ssh(`sha256sum -- ${shellQuote(finalApk)} | awk '{print $1}'`);
  if (remoteHash !== apkSha) throw new Error('Uploaded APK SHA-256 does not match catalog');
  run('sftp', ['-b', '-', ...sftpBase, target], `put ${sftpQuote(catalogPath)} ${sftpQuote(tempCatalog)}\n`);
  ssh(`set -eu; test -f ${shellQuote(finalApk)}; actual=$(sha256sum -- ${shellQuote(finalApk)} | awk '{print $1}'); [ "$actual" = ${shellQuote(apkSha)} ]; mv -f -- ${shellQuote(tempCatalog)} ${shellQuote(root + '/catalog.json')}; test "$(sha256sum -- ${shellQuote(root + '/catalog.json')} | awk '{print $1}')" = ${shellQuote(crypto.createHash('sha256').update(fs.readFileSync(catalogPath)).digest('hex'))}`);
  const liveText = run('curl', ['--fail', '--silent', '--show-error', '--max-time', '30', catalogUrl]);
  const live = JSON.parse(liveText);
  for (const field of ['schemaVersion', 'packageName', 'versionCode', 'versionName', 'minSdk', 'apkPath', 'apkSize', 'sha256']) {
    if (live[field] !== catalog[field]) throw new Error(`Live catalog field ${field} does not match the uploaded release`);
  }
  console.log(JSON.stringify({ status: 'deployed-and-verified', versionName: identity.versionName, versionCode: identity.versionCode, apkPath: catalog.apkPath, sha256: apkSha, catalogUrl }));
}
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  deploy().catch(error => { console.error(error.message); process.exitCode = 1; });
}
