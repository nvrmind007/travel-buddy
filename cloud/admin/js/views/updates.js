import { h, fill, field, fmtDate } from '../dom.js';
import { Cloud } from '../cloud.js';
import { isHttpsUrl } from '../util.js';

export function mount(root, ctx) {
  const f = {
    code: h('input', { id: 'up-code', type: 'number', min: '0' }), name: h('input', { id: 'up-name', placeholder: '1.2.3' }),
    min: h('input', { id: 'up-min', type: 'number', min: '0' }), apk: h('input', { id: 'up-apk', type: 'url', placeholder: 'https://github.com/.../releases/download/.../app.apk' }),
    notes: h('textarea', { id: 'up-notes', placeholder: 'What is new, in plain words' }),
    cver: h('input', { id: 'up-cver', type: 'number', min: '0' }), curl: h('input', { id: 'up-curl', type: 'url', placeholder: 'https://... (optional)' }),
  };
  const warn = h('div'), msg = h('div'), cur = h('div');
  const check = () => {
    const l = Number(f.code.value), m = Number(f.min.value);
    fill(warn, f.code.value !== '' && f.min.value !== '' && m > l ? h('div', { class: 'notice bad', id: 'up-warn', text: 'The minimum version (' + m + ') is higher than the latest version (' + l + '). Every user would be told to update to a version that does not exist.' }) : null);
  };
  for (const e of [f.code, f.min]) e.addEventListener('input', check);
  let filled = false;
  const fillOnce = (a) => { if (filled || !a) return; filled = true; f.code.value = a.latestVersionCode ?? ''; f.name.value = a.latestVersionName || ''; f.min.value = a.minVersionCode ?? ''; f.apk.value = a.apkUrl || ''; f.notes.value = a.notes || ''; f.cver.value = a.contentVersion ?? ''; f.curl.value = a.contentUrl || ''; check(); };
  const build = () => {
    const code = Number(f.code.value), min = Number(f.min.value);
    if (!Number.isInteger(code) || code < 0 || f.code.value === '') throw new Error('Latest version code must be a whole number.');
    if (!Number.isInteger(min) || min < 0 || f.min.value === '') throw new Error('Minimum version code must be a whole number.');
    if (!f.name.value.trim()) throw new Error('Add the version name, like 1.2.3.');
    if (!isHttpsUrl(f.apk.value.trim())) throw new Error('The APK link must start with https://.');
    if (f.curl.value.trim() && !isHttpsUrl(f.curl.value.trim())) throw new Error('The content link must start with https://.');
    return { latestVersionCode: code, latestVersionName: f.name.value.trim(), minVersionCode: min, apkUrl: f.apk.value.trim(), notes: f.notes.value.trim(), contentVersion: Number(f.cver.value || 0), contentUrl: f.curl.value.trim() };
  };
  const save = h('button', { class: 'primary', id: 'up-save', text: 'Save', onclick: async () => {
    fill(msg);
    try {
      const d = build();
      if (d.minVersionCode > d.latestVersionCode && !(await ctx.confirm('Minimum is higher than latest', 'This looks like a mistake. Save anyway?', { ok: 'Save anyway', danger: true }))) return;
      await ctx.cloud.set(['appconfig', 'current'], { ...d, updatedAt: Cloud.now() });
      await ctx.audit('appupdate.save', 'appconfig/current', d.latestVersionName + ' (' + d.latestVersionCode + '), min ' + d.minVersionCode);
      fill(msg, h('div', { class: 'notice ok', text: 'Saved.' }));
    } catch (e) { fill(msg, h('div', { class: 'notice bad', text: e.message })); }
  } });
  const notify = h('button', { id: 'up-notify', text: 'Notify users', onclick: async () => {
    fill(msg);
    const a = ctx.store.appconfig;
    if (!a) return fill(msg, h('div', { class: 'notice bad', text: 'Save the update first.' }));
    if (!(await ctx.confirm('Notify all users?', 'A push "Update available" goes to everyone who has the app.', { ok: 'Notify' }))) return;
    await ctx.audit('appupdate.notify', 'topic:all', a.latestVersionName);
    const r = await ctx.push({ target: { topic: 'all' }, title: 'Update available', body: 'Travel Buddy ' + (a.latestVersionName || '') + ' is ready. Tap to update.', data: { type: 'update', versionCode: a.latestVersionCode } });
    fill(msg, h('div', { class: 'notice ' + (r.ok ? 'ok' : 'bad'), text: r.ok ? 'Pushed (' + (r.sent ?? '?') + ' sent).' : 'Push failed: ' + r.error }));
  } });
  root.append(h('h1', { text: 'App updates' }), cur,
    h('div', { class: 'card' }, h('div', { class: 'row' }, field('Latest version code', f.code), field('Latest version name', f.name), field('Minimum version code', f.min, 'Older apps are asked to update.')),
      warn, field('APK download link', f.apk, 'A GitHub Releases link.'), field('Release notes', f.notes),
      h('div', { class: 'row' }, field('Content version', f.cver), field('Content link', f.curl)),
      h('div', { class: 'row' }, save, notify), msg));
  const render = () => {
    const a = ctx.store.appconfig;
    fill(cur, a ? h('div', { class: 'notice ok', id: 'up-current', text: 'Current: ' + a.latestVersionName + ' (code ' + a.latestVersionCode + '), minimum ' + a.minVersionCode + ', saved ' + fmtDate(a.updatedAt) } ) : h('p', { class: 'hint', text: 'Nothing saved yet.' }));
    fillOnce(a);
  };
  render();
  return ctx.subscribe(render);
}
