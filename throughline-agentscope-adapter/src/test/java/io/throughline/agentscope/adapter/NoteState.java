package io.throughline.agentscope.adapter;

import io.agentscope.core.state.State;

/**
 * 测试用状态值：验证官方状态存储在平台运行期数据源上的读写与版本控制。
 */
public record NoteState(String note) implements State {
}
