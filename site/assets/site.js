'use strict';

/** 在浅色与深色之间切换，跨页面保留选择。
 * @param 无。
 * @returns {void} 直接更新文档主题。
 * Callers: base.html 主题按钮的 click 事件。
 */
function switchTheme() {
  const root = document.documentElement;
  root.dataset.theme = root.dataset.theme === 'light' ? 'dark' : 'light';
  localStorage.setItem('obelisk-theme', root.dataset.theme);
}
document.querySelector('.theme-switch').addEventListener('click', switchTheme);

const gallery = document.querySelector('dialog');
const shots = Array.from(document.querySelectorAll('.shot'));
let current = 0;

/** 在弹窗中显示截图，首尾循环。
 * @param {number} index 从 0 开始的截图序号。
 * @returns {void} 同时更新无障碍描述与进度。
 * Callers: site.js 的 openShot、controlGallery、navigateGallery。
 */
function showShot(index) {
  current = (index + shots.length) % shots.length;
  const photo = gallery.querySelector('img');
  const selected = shots[current];
  photo.src = selected.href;
  photo.alt = selected.querySelector('img').alt;
  gallery.querySelector('p').textContent = `${photo.alt}　${current + 1} / ${shots.length}`;
}

/** 打开选中的截图，保留浏览器原生的修饰键新标签行为。
 * @param {MouseEvent} event 缩略图点击事件。
 * @returns {void} 不返回值。
 * Callers: gallery.html 各截图链接的 click 事件。
 */
function openShot(event) {
  if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
  event.preventDefault();
  showShot(shots.indexOf(event.currentTarget));
  gallery.showModal();
}

/** 处理预览按钮或背景点击。
 * @param {MouseEvent} event 对话框收到的点击事件。
 * @returns {void} 不返回值。
 * Callers: gallery.html 的 dialog 点击事件。
 */
function controlGallery(event) {
  if (event.target.closest('.prev')) showShot(current - 1);
  if (event.target.closest('.next')) showShot(current + 1);
  if (event.target === gallery || event.target.closest('.close')) gallery.close();
}

/** 在预览窗口内用左右键换图，Esc 交由原生对话框处理。
 * @param {KeyboardEvent} event 预览弹窗的按键事件。
 * @returns {void} 不返回值。
 * Callers: gallery.html 的 dialog 按键事件。
 */
function navigateGallery(event) {
  if (event.key === 'ArrowLeft') showShot(current - 1);
  if (event.key === 'ArrowRight') showShot(current + 1);
}
if (gallery) {
  for (const shot of shots) shot.addEventListener('click', openShot);
  gallery.addEventListener('click', controlGallery);
  gallery.addEventListener('keydown', navigateGallery);
}

/** 复制代码或提示词，剪贴板权限受限时选中文本以便手动复制。
 * @param {MouseEvent} event 复制按钮的点击事件。
 * @returns {Promise<void>} 反馈结束后恢复按钮。
 * Callers: site.js 为文档代码块创建的复制按钮。
 */
async function copyExample(event) {
  const button = event.currentTarget;
  const code = button.previousElementSibling;
  const icon = button.innerHTML;
  button.disabled = true;
  try {
    await navigator.clipboard.writeText(code.textContent.trimEnd());
    button.textContent = document.body.dataset.copied;
  } catch (error) {
    if (error.name !== 'NotAllowedError') throw error;
    const range = document.createRange();
    range.selectNodeContents(code);
    document.getSelection().removeAllRanges();
    document.getSelection().addRange(range);
    button.textContent = document.body.dataset.manual;
  }
  button.dataset.done = 'true';
  await new Promise(restoreDelay);
  button.innerHTML = icon;
  button.disabled = false;
  delete button.dataset.done;
}

/** 保留复制结果，以便用户阅读。
 * @param {Function} resolve 结束本次提示的 Promise 回调。
 * @returns {void} 不返回值。
 * Callers: site.js:copyExample。
 */
function restoreDelay(resolve) {
  window.setTimeout(resolve, 1700);
}
if (navigator.clipboard) {
  for (const code of document.querySelectorAll('pre > code')) {
    const button = document.createElement('button');
    button.className = 'icon-btn copy';
    button.title = document.body.dataset.copy;
    button.setAttribute('aria-label', document.body.dataset.copy);
    button.innerHTML = '<svg aria-hidden="true"><use href="#copy"/></svg>';
    button.addEventListener('click', copyExample);
    code.after(button);
  }
}

const languages = document.querySelector('.languages');

/** 关闭语言列表，选中语言后由对应页面的静态链接完成跳转。
 * @param {Event} event 文档点击、焦点移动或键盘事件。
 * @returns {void} Esc 关闭时将焦点移回语言按钮。
 * Callers: document 的 click、focusin 和 keydown 事件。
 */
function dismissLanguages(event) {
  if (!languages.open) return;
  if (event.type === 'keydown') {
    if (event.key !== 'Escape') return;
    languages.open = false;
    languages.querySelector('summary').focus();
  } else if (!languages.contains(event.target)) {
    languages.open = false;
  }
}
for (const type of ['click', 'focusin', 'keydown']) document.addEventListener(type, dismissLanguages);
