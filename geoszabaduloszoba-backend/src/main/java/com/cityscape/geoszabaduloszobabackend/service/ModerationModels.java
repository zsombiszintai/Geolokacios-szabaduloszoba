package com.cityscape.geoszabaduloszobabackend.service;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi.ChatCompletionRequest.ResponseFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public record ModerationModels(
        @Value("${spring.ai.openai.chat.options.model}") String moderator,
        @Value("${cityscape.moderation.reviewer-model}") String reviewer,
        @Value("${spring.ai.openai.chat.options.temperature}") float temperature) {

    Prompt moderation(String instructions, String input) {
        return jsonPrompt(moderator, temperature, instructions, input);
    }

    Prompt review(String instructions, String input) {
        return jsonPrompt(reviewer, 0.0f, instructions, input);
    }

    Prompt proposal(String instructions, String input) {
        return jsonPrompt(reviewer, 0.5f, instructions, input);
    }

    private static Prompt jsonPrompt(String model, float temperature, String instructions, String input) {
        var options = new OpenAiChatOptions();
        options.setModel(model);
        options.setTemperature(temperature);
        options.setResponseFormat(new ResponseFormat(ResponseFormat.Type.JSON_OBJECT));
        return new Prompt(List.of(new SystemMessage(instructions), new UserMessage(input)), options);
    }
}
