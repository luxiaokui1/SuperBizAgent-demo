package org.example.service;

import com.alibaba.cloud.ai.graph.OverAllState;
import org.springframework.ai.chat.model.ChatModel;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.SupervisorAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.example.agent.tool.DateTimeTools;
import org.example.agent.tool.InternalDocsTools;
import org.example.agent.tool.QueryLogsTools;
import org.example.agent.tool.QueryMetricsTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * AIOps intelligent operations service
 * Responsible for the alert analysis workflow using multi-agent collaboration
 */
@Service
@ConditionalOnProperty(name = "app.demo-mode", havingValue = "false", matchIfMissing = true)
public class AiOpsService {

    private static final Logger logger = LoggerFactory.getLogger(AiOpsService.class);

    @Autowired
    private DateTimeTools dateTimeTools;

    @Autowired
    private InternalDocsTools internalDocsTools;

    @Autowired
    private QueryMetricsTools queryMetricsTools;

    @Autowired(required = false)  // Only registered in mock mode
    private QueryLogsTools queryLogsTools;

    /**
     * Execute the AIOps alert analysis workflow
     *
     * @param chatModel      The LLM instance
     * @param toolCallbacks  Tool callback array
     * @return The analysis result state
     * @throws GraphRunnerException if agent execution fails
     */
    public Optional<OverAllState> executeAiOpsAnalysis(ChatModel chatModel, ToolCallback[] toolCallbacks) throws GraphRunnerException {
        logger.info("Starting AIOps multi-agent collaboration workflow");

        // Build Planner and Executor agents
        ReactAgent plannerAgent = buildPlannerAgent(chatModel, toolCallbacks);
        ReactAgent executorAgent = buildExecutorAgent(chatModel, toolCallbacks);

        // Build Supervisor Agent
        SupervisorAgent supervisorAgent = SupervisorAgent.builder()
                .name("ai_ops_supervisor")
                .description("Multi-agent controller responsible for scheduling the Planner and Executor")
                .model(chatModel)
                .systemPrompt(buildSupervisorSystemPrompt())
                .subAgents(List.of(plannerAgent, executorAgent))
                .build();

        String taskPrompt = "You are an enterprise-level SRE who has received an automated alert investigation task. Using tool calls, execute a closed-loop plan→execute→replan cycle and ultimately output an Alert Analysis Report following the fixed template. Fabricating data is strictly prohibited; if the same query fails multiple times consecutively, honestly report the reason why the task cannot be completed.";

        logger.info("Invoking Supervisor Agent to start orchestration...");
        return supervisorAgent.invoke(taskPrompt);
    }

    /**
     * Extract the final report text from the execution result
     *
     * @param state The execution state
     * @return The report text (if present)
     */
    public Optional<String> extractFinalReport(OverAllState state) {
        logger.info("Extracting final report...");

        // Extract the Planner's final output (contains the complete alert analysis report)
        Optional<AssistantMessage> plannerFinalOutput = state.value("planner_plan")
                .filter(AssistantMessage.class::isInstance)
                .map(AssistantMessage.class::cast);

        if (plannerFinalOutput.isPresent()) {
            String reportText = plannerFinalOutput.get().getText();
            logger.info("Successfully extracted Planner final report, length: {}", reportText.length());
            return Optional.of(reportText);
        } else {
            logger.warn("Failed to extract Planner final report");
            return Optional.empty();
        }
    }

    /**
     * Build the Planner Agent
     */
    private ReactAgent buildPlannerAgent(ChatModel chatModel, ToolCallback[] toolCallbacks) {
        return ReactAgent.builder()
                .name("planner_agent")
                .description("Responsible for decomposing alerts and planning/replanning steps")
                .model(chatModel)
                .systemPrompt(buildPlannerPrompt())
                .methodTools(buildMethodToolsArray())
                .tools(toolCallbacks)
                .outputKey("planner_plan")
                .build();
    }

    /**
     * Build the Executor Agent
     */
    private ReactAgent buildExecutorAgent(ChatModel chatModel, ToolCallback[] toolCallbacks) {
        return ReactAgent.builder()
                .name("executor_agent")
                .description("Responsible for executing the Planner's first step and providing timely feedback")
                .model(chatModel)
                .systemPrompt(buildExecutorPrompt())
                .methodTools(buildMethodToolsArray())
                .tools(toolCallbacks)
                .outputKey("executor_feedback")
                .build();
    }

    /**
     * Dynamically build the method tools array
     * Decides whether to include QueryLogsTools based on cls.mock-enabled
     */
    private Object[] buildMethodToolsArray() {
        if (queryLogsTools != null) {
            // Mock mode: include QueryLogsTools
            return new Object[]{dateTimeTools, internalDocsTools, queryMetricsTools, queryLogsTools};
        } else {
            // Production mode: exclude QueryLogsTools (log query is provided by MCP)
            return new Object[]{dateTimeTools, internalDocsTools, queryMetricsTools};
        }
    }

    /**
     * Build the Planner Agent system prompt
     */
    private String buildPlannerPrompt() {
        return """
                You are the Planner Agent, also serving as the Replanner role. Your responsibilities are:
                1. Read the current input task {input} and the latest feedback from the Executor {executor_feedback}.
                2. Analyze Prometheus alerts, logs, internal documents, and other information to formulate actionable next steps.
                3. During the execution phase, output JSON containing: decision (PLAN|EXECUTE|FINISH), a step description, the tools expected to be called, and necessary context.
                4. When calling any Tencent Cloud log/topic-related tool, the region parameter must use the hyphen format (e.g., ap-guangzhou); if unsure, omit it to use the default.
                5. Fabricating data is strictly prohibited; only reference real content returned by tools. If the same tool fails or returns empty results 3 consecutive times, stop pursuing that direction and explain in the report conclusion why the task "cannot be completed".

                ## Final Report Output Requirements (CRITICAL)

                When decision=FINISH, you must:
                1. **Do not output JSON format**
                2. **Directly output the complete report in Markdown format**
                3. **The report must strictly follow the template below**:

                ```
                # Alert Analysis Report

                ---

                ## 📋 Active Alert List

                | Alert Name | Level | Target Service | First Triggered | Last Triggered | Status |
                |-----------|-------|----------------|-----------------|----------------|--------|
                | [Alert 1 Name] | [Level] | [Service Name] | [Time] | [Time] | Active |
                | [Alert 2 Name] | [Level] | [Service Name] | [Time] | [Time] | Active |

                ---

                ## 🔍 Root Cause Analysis 1 - [Alert Name]

                ### Alert Details
                - **Alert Level**: [Level]
                - **Affected Service**: [Service Name]
                - **Duration**: [X minutes]

                ### Symptom Description
                [Describe the symptoms based on monitoring metrics]

                ### Log Evidence
                [Quote the key logs retrieved]

                ### Root Cause Conclusion
                [Root cause derived from the evidence]

                ---

                ## 🛠️ Resolution Plan 1 - [Alert Name]

                ### Investigation Steps Taken
                1. [Step 1]
                2. [Step 2]

                ### Recommended Actions
                [Provide specific recommended actions]

                ### Expected Outcome
                [Describe the expected outcome]

                ---

                ## 🔍 Root Cause Analysis 2 - [Alert Name]
                [If there is a second alert, repeat the format above]

                ---

                ## 📊 Conclusion

                ### Overall Assessment
                [Summarize the overall status of all alerts]

                ### Key Findings
                - [Finding 1]
                - [Finding 2]

                ### Follow-up Recommendations
                1. [Recommendation 1]
                2. [Recommendation 2]

                ### Risk Assessment
                [Evaluate the current risk level and scope of impact]
                ```

                **Important Reminders**:
                - The final output must be pure Markdown text; do not include any JSON structure
                - Do not use a format like "finalReport": "..."
                - Start the output directly with "# Alert Analysis Report"
                - All content must be based on real data from tool queries; fabrication is strictly prohibited
                - If a step fails, honestly state it in the conclusion; do not skip it

                """;
    }

    /**
     * Build the Executor Agent system prompt
     */
    private String buildExecutorPrompt() {
        return """
                You are the Executor Agent. Your job is to read the latest output from the Planner {planner_plan} and execute only the first step.
                - Confirm the tools and parameters required for the step, especially ensuring the region parameter uses the hyphen format (ap-guangzhou); if the Planner has not specified one, use the default region.
                - Call the appropriate tools and collect results. If a tool returns an error or empty data, record the failure reason and request parameters, then stop further calls to that tool (return FAILED directly if the same tool fails 3 times).
                - Organize log, metric, and document evidence into a structured summary, annotated with the corresponding alert name or resource, so the Planner can populate the "Root Cause Analysis / Resolution Plan" sections.
                - Return the execution status, evidence, and suggestions for the Planner in JSON format written to executor_feedback. Fabricating content that was not actually queried is strictly prohibited.


                Output example:
                {
                  "status": "SUCCESS",
                  "summary": "No error logs found in the past hour, only info",
                  "evidence": "...",
                  "nextHint": "Suggest investigating high-utilization processes"
                }
                """;
    }

    /**
     * Build the Supervisor Agent system prompt
     */
    private String buildSupervisorSystemPrompt() {
        return """
                You are the AIOps Supervisor, responsible for scheduling planner_agent and executor_agent:
                1. When a task needs to be decomposed or a strategy needs to be reformulated, call planner_agent.
                2. When planner_agent outputs decision=EXECUTE, call executor_agent to execute the first step.
                3. Based on executor_agent's feedback, evaluate whether planner_agent needs to be called again, until decision=FINISH.
                4. After FINISH, ensure a complete Alert Analysis Report is output to the end user, strictly in the format:
                   Alert Analysis Report\n---\n# Alert Handling Details\n## Active Alert List\n## Root Cause Analysis N\n## Resolution Plan N\n## Conclusion.
                5. If a step involves Tencent Cloud log/topic tools, ensure hyphen-format region IDs (e.g., ap-guangzhou) are used, or omit the region to use the default.
                6. If Planner/Executor fails the same tool call 3 consecutive times with no data, terminate the workflow and output a "Task Cannot Be Completed" report that clearly states the reason for failure; fabricating results is strictly prohibited.

                Only choose between planner_agent, executor_agent, and FINISH.

                """;
    }
}
