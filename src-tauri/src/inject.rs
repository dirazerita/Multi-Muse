//! Skrip kecil untuk menyisipkan teks ke kolom chat halaman akun.
//!
//! Teks hanya diisi ke kolom ketik. Pesan baru dikirim bila pengguna
//! sendiri mencentang "kirim otomatis" untuk siaran itu.

/// Fungsi JS: `(text, send) -> JSON string {state, ...}`.
/// state: "done", "wait" (halaman/kolom belum siap) atau "error".
const INSERT_FN: &str = r#"(function (text, send) {
  try {
    if (document.readyState !== 'complete') return JSON.stringify({ state: 'wait' });
    const W = window;
    if (W.__mmInsertDone === text + '|' + send) return JSON.stringify({ state: 'done', again: true });
    const visible = (el) => {
      if (!el) return false;
      const r = el.getBoundingClientRect();
      const cs = getComputedStyle(el);
      return r.width > 40 && r.height > 14 && cs.visibility !== 'hidden' && cs.display !== 'none';
    };
    const cands = Array.from(document.querySelectorAll('textarea, [contenteditable="true"], [contenteditable="plaintext-only"], div[role="textbox"]'))
      .filter((el) => visible(el) && !el.closest('[aria-hidden="true"]') && !el.readOnly && !el.disabled);
    if (!cands.length) return JSON.stringify({ state: 'wait' });
    // Pilih kolom yang paling bawah (biasanya kolom chat utama).
    cands.sort((a, b) => b.getBoundingClientRect().bottom - a.getBoundingClientRect().bottom);
    const el = cands[0];
    el.focus();
    if (el.tagName === 'TEXTAREA') {
      const setter = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set;
      const prev = el.value ? el.value + (el.value.endsWith('\n') ? '' : '\n') : '';
      setter.call(el, prev + text);
      el.dispatchEvent(new Event('input', { bubbles: true }));
    } else {
      const sel = window.getSelection();
      const range = document.createRange();
      range.selectNodeContents(el);
      range.collapse(false);
      sel.removeAllRanges();
      sel.addRange(range);
      if (!document.execCommand('insertText', false, text)) {
        el.dispatchEvent(new InputEvent('beforeinput', { inputType: 'insertText', data: text, bubbles: true, cancelable: true }));
      }
    }
    W.__mmInsertDone = text + '|' + send;
    if (send) {
      setTimeout(() => {
        const scope = el.closest('form') || el.parentElement?.parentElement?.parentElement || document;
        const btns = Array.from(scope.querySelectorAll('button')).filter((b) => visible(b) && !b.disabled);
        const btn = btns.find((b) => b.type === 'submit') ||
          btns.find((b) => /send|kirim|submit|发送/i.test((b.getAttribute('aria-label') || '') + ' ' + (b.title || '') + ' ' + (b.textContent || '')));
        if (btn) btn.click();
        else el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
      }, 700);
    }
    return JSON.stringify({ state: 'done' });
  } catch (e) {
    return JSON.stringify({ state: 'error', message: String((e && e.message) || e).slice(0, 120) });
  }
})"#;

/// Bangun skrip lengkap dengan teks yang di-escape sebagai JSON.
pub fn insert_script(text: &str, send: bool) -> String {
  let text_json = serde_json::to_string(text).unwrap_or_else(|_| "\"\"".into());
  format!("{INSERT_FN}({text_json}, {send})")
}

#[cfg(test)]
mod tests {
  use super::*;

  #[test]
  fn text_is_escaped() {
    let s = insert_script("halo \"dunia\"\n</script>", true);
    assert!(s.contains(r#""halo \"dunia\"\n</script>""#));
    assert!(s.ends_with(", true)"));
  }
}
