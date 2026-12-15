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
let swipeStart;

/** 在弹窗中显示截图，首尾循环。
 * @param {number} index 从 0 开始的截图序号。
 * @returns {void} 同时更新无障碍描述与进度。
 * Callers: site.js 的 openShot、controlGallery、navigateGallery、swipeShot。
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

/** 识别预览图上的单指横滑，双指缩放和放大后的平移交给浏览器。
 * @param {TouchEvent} event 预览图的触摸事件。
 * @returns {void} 仅当横向位移达到阈值时切换截图。
 * Callers: gallery.html 预览图片的 touchstart、touchmove、touchend 和 touchcancel 事件。
 */
function swipeShot(event) {
  if (event.type === 'touchcancel' || event.touches.length > 1 || window.visualViewport.scale > 1) {
    swipeStart = null;
    return;
  }
  if (event.type === 'touchstart') {
    swipeStart = event.touches[0];
    return;
  }
  if (!swipeStart) return;
  if (event.type === 'touchmove') {
    // 避免预览图上的快速滑动触发惯性滚动，影响紧随其后的按钮点击。
    if (event.cancelable) event.preventDefault();
    return;
  }
  const end = event.changedTouches[0];
  const dx = end.clientX - swipeStart.clientX;
  const dy = end.clientY - swipeStart.clientY;
  swipeStart = null;
  if (Math.abs(dx) > Math.max(40, Math.abs(dy) * 1.5)) showShot(current + (dx < 0 ? 1 : -1));
}
if (gallery) {
  for (const shot of shots) shot.addEventListener('click', openShot);
  gallery.addEventListener('click', controlGallery);
  gallery.addEventListener('keydown', navigateGallery);
  const photo = gallery.querySelector('img');
  for (const type of ['touchstart', 'touchmove', 'touchend', 'touchcancel']) {
    photo.addEventListener(type, swipeShot, { passive: type !== 'touchmove' });
  }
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

const compact = window.matchMedia('(max-width: 830px)');
const siteMenu = document.querySelector('.site-menu');
const languages = document.querySelector('.languages');
const chapters = document.querySelector('.chapters details');

/** 宽屏常驻导航和章节列表，进入窄屏时由用户按需展开。
 * @param 无。
 * @returns {void} 同步原生折叠控件的展开状态。
 * Callers: site.js 初始化及 compact 的 change 事件。
 */
function layoutMenus() {
  siteMenu.open = !compact.matches;
  if (chapters) chapters.open = !compact.matches;
  languages.open = false;
}
layoutMenus();
compact.addEventListener('change', layoutMenus);

/** 点击或聚焦弹出菜单以外的区域时关闭菜单，Esc 关闭并还原焦点。
 * @param {Event} event 文档点击、焦点移动或键盘事件。
 * @returns {void} 宽屏导航始终可见。
 * Callers: document 的 click、focusin 和 keydown 事件。
 */
function dismissMenu(event) {
  const menu = languages.open ? languages : siteMenu;
  if (!menu.open || (menu === siteMenu && !compact.matches)) return;
  if (event.type === 'keydown') {
    if (event.key !== 'Escape') return;
    menu.open = false;
    menu.querySelector('summary').focus();
  } else if (!menu.contains(event.target) || (event.type === 'click' && event.target.closest('a'))) {
    menu.open = false;
  }
}
for (const type of ['click', 'focusin', 'keydown']) document.addEventListener(type, dismissMenu);
