package com.example.opsaiagent.agent.config;

import com.example.opsaiagent.agent.supervisor.SupervisorAgent;
import com.example.opsaiagent.automation.diagnosis.DiagnosisAgent;
import com.example.opsaiagent.automation.troubleshoot.RootCauseAgent;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 专职 Agent 的 LangChain4j AiService 注册。
 *
 * 各 Agent 上下文与聊天窗口隔离；工具授权、参数白名单与预算由服务端编排控制，
 * Agent 本身不持有其他 Agent 引用。
 */
@Configuration
public class AgentServiceConfig {

    /**
     * 注册总控路由 Agent。
     *
     * @param chatModel 生产聊天模型
     * @return 总控路由 Agent
     */
    @Bean
    public SupervisorAgent supervisorAgent(ChatModel chatModel) {
        return AiServices.builder(SupervisorAgent.class).chatModel(chatModel).build();
    }

    /**
     * 注册根因综合 Agent。
     *
     * @param chatModel 生产聊天模型
     * @return 根因综合 Agent
     */
    @Bean
    public RootCauseAgent rootCauseAgent(ChatModel chatModel) {
        return AiServices.builder(RootCauseAgent.class).chatModel(chatModel).build();
    }

    /**
     * 注册单步诊断决策 Agent。
     *
     * @param chatModel 生产聊天模型
     * @return 诊断决策 Agent
     */
    @Bean
    public DiagnosisAgent diagnosisAgent(ChatModel chatModel) {
        return AiServices.builder(DiagnosisAgent.class).chatModel(chatModel).build();
    }
}
