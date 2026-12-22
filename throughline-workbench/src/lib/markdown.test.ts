import { describe, expect, it } from 'vitest';
import { isSafeHref, parseInline, parseMarkdown } from './markdown';

describe('parseMarkdown', () => {
  it('parses headings, lists, quotes, code fences and tables', () => {
    const blocks = parseMarkdown(
      [
        '# 标题',
        '',
        '## 功能需求 {#functional_requirements}',
        '',
        '- 一',
        '- 二',
        '',
        '1. 第一',
        '2. 第二',
        '',
        '> 引用一',
        '> 引用二',
        '',
        '```json',
        '{"a": 1}',
        '```',
        '',
        '| 列 A | 列 B |',
        '| --- | :---: |',
        '| a | b |',
        '',
        '普通段落第一行',
        '第二行',
      ].join('\n'),
    );

    expect(blocks.map((block) => block.type)).toEqual([
      'heading',
      'heading',
      'list',
      'list',
      'quote',
      'code',
      'table',
      'paragraph',
    ]);
    expect(blocks[0]).toEqual({ type: 'heading', level: 1, text: '标题' });
    expect(blocks[1]).toEqual({ type: 'heading', level: 2, text: '功能需求' });
    expect(blocks[2]).toEqual({ type: 'list', ordered: false, items: ['一', '二'] });
    expect(blocks[3]).toEqual({ type: 'list', ordered: true, items: ['第一', '第二'] });
    expect(blocks[4]).toEqual({ type: 'quote', lines: ['引用一', '引用二'] });
    expect(blocks[5]).toEqual({ type: 'code', language: 'json', content: '{"a": 1}' });
    expect(blocks[6]).toEqual({ type: 'table', rows: [['列 A', '列 B'], ['a', 'b']] });
    expect(blocks[7]).toEqual({ type: 'paragraph', text: '普通段落第一行 第二行' });
  });

  it('handles unclosed fences, CRLF, empty input and plain paragraphs', () => {
    expect(parseMarkdown('')).toEqual([]);
    expect(parseMarkdown('段落一\r\n\r\n段落二\r\n')).toEqual([
      { type: 'paragraph', text: '段落一' },
      { type: 'paragraph', text: '段落二' },
    ]);
    expect(parseMarkdown('```\n未闭合代码')).toEqual([{ type: 'code', language: '', content: '未闭合代码' }]);
    expect(parseMarkdown('~~~txt\n代码\n~~~')).toEqual([{ type: 'code', language: 'txt', content: '代码' }]);
    expect(parseMarkdown('段落\n# 紧邻标题')).toEqual([
      { type: 'paragraph', text: '段落' },
      { type: 'heading', level: 1, text: '紧邻标题' },
    ]);
    expect(parseMarkdown('普通\n> 引用')).toEqual([
      { type: 'paragraph', text: '普通' },
      { type: 'quote', lines: ['引用'] },
    ]);
    expect(parseMarkdown('普通\n- 列表')).toEqual([
      { type: 'paragraph', text: '普通' },
      { type: 'list', ordered: false, items: ['列表'] },
    ]);
  });
});

describe('parseInline', () => {
  it('renders safe links, bold and inline code', () => {
    expect(parseInline('前 **加粗** 和 `代码` 后 [文档](https://example.com/a)')).toEqual([
      { type: 'text', text: '前 ' },
      { type: 'bold', text: '加粗' },
      { type: 'text', text: ' 和 ' },
      { type: 'code', text: '代码' },
      { type: 'text', text: ' 后 ' },
      { type: 'link', text: '文档', href: 'https://example.com/a' },
    ]);
  });

  it('keeps raw HTML as inert text and drops unsafe link targets', () => {
    const tokens = parseInline('<img src=x onerror=alert(1)> [点我](javascript:alert(1)) [好](mailto:a@b.com)');
    expect(tokens.some((token) => token.type === 'link' && token.href.startsWith('javascript'))).toBe(false);
    expect(tokens.filter((token) => token.type === 'link')).toEqual([
      { type: 'link', text: '好', href: 'mailto:a@b.com' },
    ]);
    const text = tokens.map((token) => ('text' in token ? token.text : '')).join('');
    expect(text).toContain('<img src=x onerror=alert(1)>');
    expect(text).toContain('点我');
  });

  it('handles unmatched markers and link edge cases', () => {
    expect(parseInline('`未闭合 **加粗')).toEqual([{ type: 'text', text: '`未闭合 **加粗' }]);
    expect(parseInline('[没有目标')).toEqual([{ type: 'text', text: '[没有目标' }]);
    expect(parseInline('[标签](没有右括号')).toEqual([{ type: 'text', text: '[标签](没有右括号' }]);
    expect(parseInline('[相对](/docs/a)')).toEqual([{ type: 'link', text: '相对', href: '/docs/a' }]);
    expect(parseInline('普通文本')).toEqual([{ type: 'text', text: '普通文本' }]);
  });
});

describe('isSafeHref', () => {
  it('allows http, https, mailto and relative paths only', () => {
    expect(isSafeHref('https://example.com')).toBe(true);
    expect(isSafeHref('http://example.com')).toBe(true);
    expect(isSafeHref('mailto:a@b.com')).toBe(true);
    expect(isSafeHref('/docs/a.md')).toBe(true);
    expect(isSafeHref('./a.md')).toBe(true);
    expect(isSafeHref('#anchor')).toBe(true);
    expect(isSafeHref('')).toBe(false);
    expect(isSafeHref('javascript:alert(1)')).toBe(false);
    expect(isSafeHref('data:text/html,x')).toBe(false);
    expect(isSafeHref('//evil.example/x')).toBe(false);
    expect(isSafeHref('https://exa mple.com')).toBe(false);
    expect(isSafeHref('java\nscript:alert(1)')).toBe(false);
  });
});
