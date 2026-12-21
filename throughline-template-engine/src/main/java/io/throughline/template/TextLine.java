package io.throughline.template;

/**
 * 代码围栏之外的可见文本行。
 *
 * @param number 行号（从 1 开始）
 * @param text   行内容
 */
public record TextLine(int number, String text) {
}