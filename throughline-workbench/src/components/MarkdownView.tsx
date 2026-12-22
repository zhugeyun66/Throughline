import type { ReactNode } from 'react';
import { parseInline, parseMarkdown, type InlineToken, type MarkdownBlock } from '../lib/markdown';

function renderInline(tokens: InlineToken[]): ReactNode[] {
  return tokens.map((token, index) => {
    switch (token.type) {
      case 'code':
        return <code key={index}>{token.text}</code>;
      case 'bold':
        return <strong key={index}>{token.text}</strong>;
      case 'link':
        return (
          <a key={index} href={token.href} target="_blank" rel="noreferrer noopener">
            {token.text}
          </a>
        );
      default:
        return <span key={index}>{token.text}</span>;
    }
  });
}

function InlineText({ text }: { text: string }) {
  return <>{renderInline(parseInline(text))}</>;
}

function renderBlock(block: MarkdownBlock, index: number): ReactNode {
  switch (block.type) {
    case 'heading': {
      const level = Math.min(block.level, 4);
      const content = <InlineText text={block.text} />;
      if (level === 1) {
        return <h1 key={index}>{content}</h1>;
      }
      if (level === 2) {
        return <h2 key={index}>{content}</h2>;
      }
      if (level === 3) {
        return <h3 key={index}>{content}</h3>;
      }
      return <h4 key={index}>{content}</h4>;
    }
    case 'list':
      return block.ordered ? (
        <ol key={index}>
          {block.items.map((item, itemIndex) => (
            <li key={itemIndex}>
              <InlineText text={item} />
            </li>
          ))}
        </ol>
      ) : (
        <ul key={index}>
          {block.items.map((item, itemIndex) => (
            <li key={itemIndex}>
              <InlineText text={item} />
            </li>
          ))}
        </ul>
      );
    case 'quote':
      return (
        <blockquote key={index}>
          {block.lines.map((line, lineIndex) => (
            <p key={lineIndex}>
              <InlineText text={line} />
            </p>
          ))}
        </blockquote>
      );
    case 'code':
      return (
        <pre key={index} className="code-block">
          <code>{block.content}</code>
        </pre>
      );
    case 'table':
      return (
        <div key={index} className="table-scroll">
          <table>
            <tbody>
              {block.rows.map((row, rowIndex) => (
                <tr key={rowIndex}>
                  {row.map((cell, cellIndex) =>
                    rowIndex === 0 ? <th key={cellIndex}>{cell}</th> : <td key={cellIndex}>{cell}</td>,
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      );
    default:
      return (
        <p key={index}>
          <InlineText text={block.text} />
        </p>
      );
  }
}

/** 安全的 Markdown 预览：不注入 HTML，只把安全链接渲染为可点击元素。 */
export function MarkdownView({ content, emptyHint }: { content: string | null; emptyHint?: string }) {
  if (!content) {
    return <p className="empty-hint">{emptyHint ?? '暂无内容'}</p>;
  }
  const blocks = parseMarkdown(content);
  return <article className="markdown-body">{blocks.map(renderBlock)}</article>;
}
