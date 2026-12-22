/** 安全的 Markdown 预览解析：只识别标题、段落、列表、引用、代码块与表格，不产生原始 HTML。 */

export type MarkdownBlock =
  | { type: 'heading'; level: number; text: string }
  | { type: 'paragraph'; text: string }
  | { type: 'list'; ordered: boolean; items: string[] }
  | { type: 'code'; language: string; content: string }
  | { type: 'quote'; lines: string[] }
  | { type: 'table'; rows: string[][] };

const HEADING = /^(#{1,6})\s+(.*)$/;
const UNORDERED = /^\s*[-*+]\s+(.*)$/;
const ORDERED = /^\s*\d+[.)]\s+(.*)$/;
const FENCE = /^\s*(```|~~~)(.*)$/;
const TABLE_SEPARATOR = /^\s*\|?(\s*:?-+:?\s*\|)+\s*:?-+:?\s*\|?\s*$/;

export function parseMarkdown(markdown: string): MarkdownBlock[] {
  const lines = markdown.replace(/\r\n?/g, '\n').split('\n');
  const blocks: MarkdownBlock[] = [];
  let index = 0;
  while (index < lines.length) {
    const line = lines[index];
    if (line.trim() === '') {
      index++;
      continue;
    }
    const fence = FENCE.exec(line);
    if (fence) {
      const marker = fence[1];
      const language = fence[2].trim();
      const content: string[] = [];
      index++;
      while (index < lines.length && !lines[index].trim().startsWith(marker)) {
        content.push(lines[index]);
        index++;
      }
      if (index < lines.length) {
        index++;
      }
      blocks.push({ type: 'code', language, content: content.join('\n') });
      continue;
    }
    const heading = HEADING.exec(line);
    if (heading) {
      blocks.push({ type: 'heading', level: heading[1].length, text: cleanHeading(heading[2]) });
      index++;
      continue;
    }
    if (line.trimStart().startsWith('>')) {
      const quoteLines: string[] = [];
      while (index < lines.length && lines[index].trimStart().startsWith('>')) {
        quoteLines.push(lines[index].trimStart().replace(/^>\s?/, ''));
        index++;
      }
      blocks.push({ type: 'quote', lines: quoteLines });
      continue;
    }
    if (UNORDERED.test(line) || ORDERED.test(line)) {
      const ordered = ORDERED.test(line);
      const items: string[] = [];
      while (index < lines.length && (ordered ? ORDERED.test(lines[index]) : UNORDERED.test(lines[index]))) {
        const match = ordered ? ORDERED.exec(lines[index]) : UNORDERED.exec(lines[index]);
        items.push(match ? match[1] : lines[index]);
        index++;
      }
      blocks.push({ type: 'list', ordered, items });
      continue;
    }
    if (line.includes('|') && index + 1 < lines.length && TABLE_SEPARATOR.test(lines[index + 1])) {
      const rows: string[][] = [splitRow(line)];
      index += 2;
      while (index < lines.length && lines[index].includes('|') && lines[index].trim() !== '') {
        rows.push(splitRow(lines[index]));
        index++;
      }
      blocks.push({ type: 'table', rows });
      continue;
    }
    const paragraph: string[] = [line.trim()];
    index++;
    while (index < lines.length && lines[index].trim() !== '') {
      const next = lines[index];
      if (FENCE.test(next) || HEADING.test(next) || next.trimStart().startsWith('>')
        || UNORDERED.test(next) || ORDERED.test(next)) {
        break;
      }
      paragraph.push(next.trim());
      index++;
    }
    blocks.push({ type: 'paragraph', text: paragraph.join(' ') });
  }
  return blocks;
}

function cleanHeading(text: string): string {
  return text.replace(/\s*\{#[^}]+\}\s*$/, '').trim();
}

function splitRow(line: string): string[] {
  return line.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((cell) => cell.trim());
}

export type InlineToken =
  | { type: 'text'; text: string }
  | { type: 'code'; text: string }
  | { type: 'bold'; text: string }
  | { type: 'link'; text: string; href: string };

export function isSafeHref(href: string): boolean {
  const trimmed = href.trim();
  if (!trimmed || /[\u0000-\u001f\u007f\s]/.test(trimmed)) {
    return false;
  }
  if (trimmed.startsWith('//')) {
    return false;
  }
  if (/^[a-z][a-z0-9+.-]*:/i.test(trimmed)) {
    return /^(https?:|mailto:)/i.test(trimmed);
  }
  return true;
}

/** 行内解析：只把安全链接变成可点击项；原始 HTML 一律作为纯文本转义显示。 */
export function parseInline(text: string): InlineToken[] {
  const tokens: InlineToken[] = [];
  let buffer = '';
  const flush = () => {
    if (buffer) {
      tokens.push({ type: 'text', text: buffer });
      buffer = '';
    }
  };
  let index = 0;
  while (index < text.length) {
    const ch = text[index];
    if (ch === '`') {
      const end = text.indexOf('`', index + 1);
      if (end > index) {
        flush();
        tokens.push({ type: 'code', text: text.slice(index + 1, end) });
        index = end + 1;
        continue;
      }
    }
    if (text.startsWith('**', index)) {
      const end = text.indexOf('**', index + 2);
      if (end > index + 2) {
        flush();
        tokens.push({ type: 'bold', text: text.slice(index + 2, end) });
        index = end + 2;
        continue;
      }
    }
    if (ch === '[') {
      const labelEnd = text.indexOf('](', index + 1);
      if (labelEnd > index) {
        const destEnd = text.indexOf(')', labelEnd + 2);
        if (destEnd > labelEnd) {
          const label = text.slice(index + 1, labelEnd);
          const href = text.slice(labelEnd + 2, destEnd).trim();
          flush();
          if (isSafeHref(href)) {
            tokens.push({ type: 'link', text: label, href });
          } else {
            tokens.push({ type: 'text', text: label });
          }
          index = destEnd + 1;
          continue;
        }
      }
    }
    buffer += ch;
    index++;
  }
  flush();
  return tokens;
}
