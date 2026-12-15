function parseHtml(html = '') {
  return new DOMParser().parseFromString(String(html || ''), 'text/html');
}

export function htmlToPlainText(html = '') {
  if (!html) return '';
  const doc = parseHtml(html.replace(/&nbsp;/gi, ' '));
  return (doc.body.textContent || '')
    .replace(/\u00a0/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function summarizeRichText(html = '', maxLength = 120) {
  const text = htmlToPlainText(html);
  if (!text) return '';
  return text.length > maxLength ? `${text.slice(0, maxLength).trim()}...` : text;
}

export function normalizeRichText(html = '') {
  if (!html) return '';
  const doc = parseHtml(html);
  doc.querySelectorAll('script, style').forEach((node) => node.remove());
  let result = doc.body.innerHTML
    .replace(/&nbsp;/gi, ' ')
    .replace(/(<br\s*\/?>\s*){3,}/gi, '<br><br>')
    .replace(/(<p>\s*<\/p>\s*){2,}/gi, '<p></p>')
    .trim();

  if (!result) {
    const text = htmlToPlainText(html);
    return text ? `<p>${text}</p>` : '';
  }

  return result;
}

export function formatDisplayDate(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const yyyy = date.getFullYear();
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}`;
}

export function decorateNewsRecord(record = {}) {
  const timeValue = record.publishTime || record.createTime || record.updateTime || '';

  return {
    ...record,
    title: htmlToPlainText(record.title || ''),
    author: htmlToPlainText(record.author || ''),
    source: htmlToPlainText(record.source || ''),
    summary: normalizeRichText(record.summary || ''),
    summaryText: summarizeRichText(record.summary || record.content || '', 92),
    content: normalizeRichText(record.content || ''),
    publishTime: timeValue,
    publishDateLabel: formatDisplayDate(timeValue)
  };
}

export function sortNewsForShowcase(records = []) {
  return [...records]
    .map(decorateNewsRecord)
    .sort((a, b) => new Date(b.publishTime || 0) - new Date(a.publishTime || 0));
}
