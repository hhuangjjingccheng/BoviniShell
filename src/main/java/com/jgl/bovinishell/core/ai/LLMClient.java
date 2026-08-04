package com.jgl.bovinishell.core.ai;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * AI 大模型客户端接口
 */
public interface LLMClient {
    
    /**
     * 发送流式请求
     * @param prompt 用户提示词
     * @param onNext 接收每个生成的数据块回调
     * @param onError 错误回调
     * @param onComplete 完成回调
     */
    void streamChat(String prompt, Consumer<String> onNext, Consumer<Throwable> onError, Runnable onComplete);
    
    /**
     * 发送非流式请求
     * @param prompt 用户提示词
     * @return 包含完整回复内容的 CompletableFuture
     */
    CompletableFuture<String> chat(String prompt);
}
