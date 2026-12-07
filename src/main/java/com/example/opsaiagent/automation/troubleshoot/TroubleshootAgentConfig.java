package com.example.opsaiagent.automation.troubleshoot;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 复用生产模型注册根因综合代理，与聊天、诊断决策上下文隔离。 */
@Configuration
public class TroubleshootAgentConfig {
    /**
     * 注册根因综合代理。
     * @param chatModel 生产聊天模型
     * @return 根因代理
     */
    @Bean
    public RootCauseAgent rootCauseAgent(ChatModel chatModel) {
        return AiServices.builder(RootCauseAgent.class).chatModel(chatModel).build();
    }
}
