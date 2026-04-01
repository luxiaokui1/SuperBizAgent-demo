// SuperBizAgent frontend application
class SuperBizAgentApp {
    constructor() {
        this.apiBaseUrl = `${window.location.origin}/api`;
        this.currentMode = 'quick'; // 'quick' or 'stream'
        this.sessionId = this.generateSessionId();
        this.isStreaming = false;
        this.currentChatHistory = []; // Message history for the current conversation
        this.chatHistories = this.loadChatHistories(); // All conversation histories
        this.isCurrentChatFromHistory = false; // Flag indicating whether the current conversation was loaded from history

        this.initializeElements();
        this.bindEvents();
        this.updateUI();
        this.initMarkdown();
        this.checkAndSetCentered();
        this.renderChatHistory();
    }

    // Initialize Markdown configuration
    initMarkdown() {
        // Wait for the marked library to finish loading
        const checkMarked = () => {
            if (typeof marked !== 'undefined') {
                try {
                    // Configure marked options
                    marked.setOptions({
                        breaks: true,  // Support GFM line breaks
                        gfm: true,     // Enable GitHub-flavored Markdown
                        headerIds: false,
                        mangle: false
                    });

                    // Configure code highlighting
                    if (typeof hljs !== 'undefined') {
                        marked.setOptions({
                            highlight: function(code, lang) {
                                if (lang && hljs.getLanguage(lang)) {
                                    try {
                                        return hljs.highlight(code, { language: lang }).value;
                                    } catch (err) {
                                        console.error('Code highlighting failed:', err);
                                    }
                                }
                                return code;
                            }
                        });
                    }
                    console.log('Markdown rendering library initialized successfully');
                } catch (e) {
                    console.error('Markdown configuration failed:', e);
                }
            } else {
                // If marked is not yet loaded, retry after a short delay
                setTimeout(checkMarked, 100);
            }
        };
        checkMarked();
    }

    // Safely render Markdown
    renderMarkdown(content) {
        if (!content) return '';

        // Check if marked is available
        if (typeof marked === 'undefined') {
            console.warn('marked library not loaded; displaying as plain text');
            return this.escapeHtml(content);
        }

        try {
            const html = marked.parse(content);
            return html;
        } catch (e) {
            console.error('Markdown rendering failed:', e);
            return this.escapeHtml(content);
        }
    }

    // Highlight code blocks
    highlightCodeBlocks(container) {
        if (typeof hljs !== 'undefined' && container) {
            try {
                container.querySelectorAll('pre code').forEach((block) => {
                    if (!block.classList.contains('hljs')) {
                        hljs.highlightElement(block);
                    }
                });
            } catch (e) {
                console.error('Code highlighting failed:', e);
            }
        }
    }

    // Initialize DOM elements
    initializeElements() {
        // Sidebar elements
        this.sidebar = document.querySelector('.sidebar');
        this.newChatBtn = document.getElementById('newChatBtn');
        this.aiOpsSidebarBtn = document.getElementById('aiOpsSidebarBtn');
        this.demoScenarioButtons = document.querySelectorAll('.demo-scenario-card');

        // Input area elements
        this.messageInput = document.getElementById('messageInput');
        this.sendButton = document.getElementById('sendButton');
        this.toolsBtn = document.getElementById('toolsBtn');
        this.toolsMenu = document.getElementById('toolsMenu');
        this.uploadFileItem = document.getElementById('uploadFileItem');
        this.modeSelectorBtn = document.getElementById('modeSelectorBtn');
        this.modeDropdown = document.getElementById('modeDropdown');
        this.currentModeText = document.getElementById('currentModeText');
        this.fileInput = document.getElementById('fileInput');

        // Chat area elements
        this.chatMessages = document.getElementById('chatMessages');
        this.loadingOverlay = document.getElementById('loadingOverlay');
        this.chatContainer = document.querySelector('.chat-container');
        this.welcomeGreeting = document.getElementById('welcomeGreeting');
        this.chatHistoryList = document.getElementById('chatHistoryList');

        // Check whether centering is needed on initialization
        this.checkAndSetCentered();
    }

    // Bind event listeners
    bindEvents() {
        // New chat
        if (this.newChatBtn) {
            this.newChatBtn.addEventListener('click', () => this.newChat());
        }

        // AI Ops button
        if (this.aiOpsSidebarBtn) {
            this.aiOpsSidebarBtn.addEventListener('click', () => this.triggerDemoScenario('service-unavailable'));
        }

        if (this.demoScenarioButtons && this.demoScenarioButtons.length > 0) {
            this.demoScenarioButtons.forEach(button => {
                button.addEventListener('click', () => {
                    this.triggerDemoScenario(button.dataset.scenarioId);
                });
            });
        }

        // Mode selector dropdown
        if (this.modeSelectorBtn) {
            this.modeSelectorBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleModeDropdown();
            });
        }

        // Dropdown item clicks
        const dropdownItems = document.querySelectorAll('.dropdown-item');
        dropdownItems.forEach(item => {
            item.addEventListener('click', (e) => {
                const mode = item.getAttribute('data-mode');
                this.selectMode(mode);
                this.closeModeDropdown();
            });
        });

        // Click outside to close dropdown
        document.addEventListener('click', (e) => {
            if (!this.modeSelectorBtn.contains(e.target) &&
                !this.modeDropdown.contains(e.target)) {
                this.closeModeDropdown();
            }
        });

        // Send message
        if (this.sendButton) {
            this.sendButton.addEventListener('click', () => this.sendMessage());
        }

        if (this.messageInput) {
            this.messageInput.addEventListener('keypress', (e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    this.sendMessage();
                }
            });
        }

        // Tools button and menu
        if (this.toolsBtn) {
            this.toolsBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleToolsMenu();
            });
        }

        // Tools menu item click events
        if (this.uploadFileItem) {
            this.uploadFileItem.addEventListener('click', () => {
                this.showNotification('File upload is disabled in the public demo. See the main repository for the full ingestion workflow.', 'info');
                this.closeToolsMenu();
            });
        }

        // Click outside to close tools menu
        document.addEventListener('click', (e) => {
            if (this.toolsBtn && this.toolsMenu &&
                !this.toolsBtn.contains(e.target) &&
                !this.toolsMenu.contains(e.target)) {
                this.closeToolsMenu();
            }
        });

        if (this.fileInput) {
            this.fileInput.addEventListener('change', (e) => this.handleFileSelect(e));
        }
    }

    // Toggle tools menu show/hide
    toggleToolsMenu() {
        if (this.toolsMenu && this.toolsBtn) {
            const wrapper = this.toolsBtn.closest('.tools-btn-wrapper');
            if (wrapper) {
                wrapper.classList.toggle('active');
            }
        }
    }

    // Close tools menu
    closeToolsMenu() {
        if (this.toolsMenu && this.toolsBtn) {
            const wrapper = this.toolsBtn.closest('.tools-btn-wrapper');
            if (wrapper) {
                wrapper.classList.remove('active');
            }
        }
    }

    // Start a new chat
    newChat() {
        if (this.isStreaming) {
            this.showNotification('Please wait for the current conversation to finish before starting a new one', 'warning');
            return;
        }

        // If there is current conversation content and it was not loaded from history, save it as a new history entry
        // If it was loaded from history, only update that history entry
        if (this.currentChatHistory.length > 0) {
            if (this.isCurrentChatFromHistory) {
                // Current conversation was loaded from history; update that history entry
                this.updateCurrentChatHistory();
            } else {
                // Current conversation is a new conversation; save as a new history entry
                this.saveCurrentChat();
            }
        }

        // Stop all ongoing operations
        this.isStreaming = false;

        // Clear the input box
        if (this.messageInput) {
            this.messageInput.value = '';
        }

        // Clear the current conversation history
        this.currentChatHistory = [];

        // Reset the flag
        this.isCurrentChatFromHistory = false;

        // Clear chat messages
        if (this.chatMessages) {
            this.chatMessages.innerHTML = '';
        }

        // Generate a new session ID
        this.sessionId = this.generateSessionId();

        // Reset mode to quick
        this.currentMode = 'quick';
        this.updateUI();

        // Re-apply centered style (ensure the chat box is centered)
        this.checkAndSetCentered();

        // Ensure the container has a transition animation
        if (this.chatContainer) {
            this.chatContainer.style.transition = 'all 0.5s ease';
        }

        // Update the chat history list
        this.renderChatHistory();
    }

    // Save the current conversation to history (new entry)
    saveCurrentChat() {
        if (this.currentChatHistory.length === 0) {
            return;
        }

        // Check whether a history entry with the same ID already exists
        const existingIndex = this.chatHistories.findIndex(h => h.id === this.sessionId);
        if (existingIndex !== -1) {
            // If it already exists, update rather than create
            this.updateCurrentChatHistory();
            return;
        }

        // Get the conversation title (use the first 30 characters of the first user message)
        const firstUserMessage = this.currentChatHistory.find(msg => msg.type === 'user');
        const title = firstUserMessage ?
            (firstUserMessage.content.substring(0, 30) + (firstUserMessage.content.length > 30 ? '...' : '')) :
            'New Chat';

        const chatHistory = {
            id: this.sessionId,
            title: title,
            messages: [...this.currentChatHistory],
            createdAt: new Date().toISOString(),
            updatedAt: new Date().toISOString()
        };

        // Add to the beginning of the history list
        this.chatHistories.unshift(chatHistory);

        // Limit the number of history entries (keep at most 50)
        if (this.chatHistories.length > 50) {
            this.chatHistories = this.chatHistories.slice(0, 50);
        }

        // Save to localStorage
        this.saveChatHistories();
    }

    // Update the history entry for the current conversation
    updateCurrentChatHistory() {
        if (this.currentChatHistory.length === 0) {
            return;
        }

        const existingIndex = this.chatHistories.findIndex(h => h.id === this.sessionId);
        if (existingIndex === -1) {
            // If it doesn't exist, call the save method
            this.saveCurrentChat();
            return;
        }

        // Update the existing history entry
        const history = this.chatHistories[existingIndex];
        history.messages = [...this.currentChatHistory];
        history.updatedAt = new Date().toISOString();

        // Update the title if the first message has changed
        const firstUserMessage = this.currentChatHistory.find(msg => msg.type === 'user');
        if (firstUserMessage) {
            const newTitle = firstUserMessage.content.substring(0, 30) + (firstUserMessage.content.length > 30 ? '...' : '');
            if (history.title !== newTitle) {
                history.title = newTitle;
            }
        }

        // Save to localStorage
        this.saveChatHistories();
    }

    // Load the conversation history list
    loadChatHistories() {
        try {
            const stored = localStorage.getItem('chatHistories');
            return stored ? JSON.parse(stored) : [];
        } catch (e) {
            console.error('Failed to load conversation histories:', e);
            return [];
        }
    }

    // Save the conversation history list to localStorage
    saveChatHistories() {
        try {
            localStorage.setItem('chatHistories', JSON.stringify(this.chatHistories));
        } catch (e) {
            console.error('Failed to save conversation histories:', e);
        }
    }

    // Render the conversation history list
    renderChatHistory() {
        if (!this.chatHistoryList) {
            return;
        }

        this.chatHistoryList.innerHTML = '';

        if (this.chatHistories.length === 0) {
            return;
        }

        this.chatHistories.forEach((history, index) => {
            const historyItem = document.createElement('div');
            historyItem.className = 'history-item';
            historyItem.dataset.historyId = history.id;

            historyItem.innerHTML = `
                <div class="history-item-content">
                    <span class="history-item-title">${this.escapeHtml(history.title)}</span>
                </div>
                <button class="history-item-delete" data-history-id="${history.id}" title="Delete">
                    <svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                        <path d="M18 6L6 18M6 6L18 18" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
                    </svg>
                </button>
            `;

            // Click a history item to load the conversation
            historyItem.addEventListener('click', (e) => {
                if (!e.target.closest('.history-item-delete')) {
                    this.loadChatHistory(history.id);
                }
            });

            // Delete a conversation history entry
            const deleteBtn = historyItem.querySelector('.history-item-delete');
            deleteBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.deleteChatHistory(history.id);
            });

            this.chatHistoryList.appendChild(historyItem);
        });
    }

    // Load a conversation history entry
    loadChatHistory(historyId) {
        const history = this.chatHistories.find(h => h.id === historyId);
        if (!history) {
            return;
        }

        // If there is current conversation content and it's a different conversation, save it first
        if (this.currentChatHistory.length > 0 && this.sessionId !== historyId) {
            if (this.isCurrentChatFromHistory) {
                // If the current conversation was also loaded from history, update it
                this.updateCurrentChatHistory();
            } else {
                // If the current conversation is a new conversation, save it as new history
                this.saveCurrentChat();
            }
        }

        // Load the history conversation
        this.sessionId = history.id;
        this.currentChatHistory = [...history.messages];
        this.isCurrentChatFromHistory = true; // Flag as loaded from history

        // Clear and re-render messages
        if (this.chatMessages) {
            this.chatMessages.innerHTML = '';
            history.messages.forEach(msg => {
                this.addMessage(msg.type, msg.content, false, false); // false = not streaming, false = don't save to history (already exists)
            });
        }

        // Update UI
        this.checkAndSetCentered();
        this.renderChatHistory();
    }

    // Delete a conversation history entry
    deleteChatHistory(historyId) {
        this.chatHistories = this.chatHistories.filter(h => h.id !== historyId);
        this.saveChatHistories();
        this.renderChatHistory();

        // If the deleted entry is the current conversation, clear it
        if (this.sessionId === historyId) {
            this.currentChatHistory = [];
            if (this.chatMessages) {
                this.chatMessages.innerHTML = '';
            }
            this.sessionId = this.generateSessionId();
            this.checkAndSetCentered();
        }
    }

    // Toggle mode dropdown menu
    toggleModeDropdown() {
        if (this.modeSelectorBtn && this.modeDropdown) {
            const wrapper = this.modeSelectorBtn.closest('.mode-selector-wrapper');
            if (wrapper) {
                wrapper.classList.toggle('active');
            }
        }
    }

    // Close mode dropdown menu
    closeModeDropdown() {
        if (this.modeSelectorBtn && this.modeDropdown) {
            const wrapper = this.modeSelectorBtn.closest('.mode-selector-wrapper');
            if (wrapper) {
                wrapper.classList.remove('active');
            }
        }
    }

    // Select a mode
    selectMode(mode) {
        if (this.isStreaming) {
            this.showNotification('Please wait for the current conversation to finish before switching modes', 'warning');
            return;
        }

        this.currentMode = mode;
        this.updateUI();

        const modeNames = {
            'quick': 'Quick',
            'stream': 'Stream'
        };

        this.showNotification(`Switched to ${modeNames[mode]} mode`, 'info');
    }

    // Update UI
    updateUI() {
        // Update mode selector display
        if (this.currentModeText) {
            const modeNames = {
                'quick': 'Quick',
                'stream': 'Stream'
            };
            this.currentModeText.textContent = modeNames[this.currentMode] || 'Quick';
        }

        // Update dropdown selected state
        const dropdownItems = document.querySelectorAll('.dropdown-item');
        dropdownItems.forEach(item => {
            const mode = item.getAttribute('data-mode');
            if (mode === this.currentMode) {
                item.classList.add('active');
            } else {
                item.classList.remove('active');
            }
        });

        // Update send button state
        if (this.sendButton) {
            this.sendButton.disabled = this.isStreaming;
        }

        // Update input box state
        if (this.messageInput) {
            this.messageInput.disabled = this.isStreaming;
            this.messageInput.placeholder = 'Public demo: use the incident cards above';
        }
    }

    // Generate a random session ID
    generateSessionId() {
        return 'session_' + Math.random().toString(36).substr(2, 9) + '_' + Date.now();
    }

    // Send a message
    async sendMessage() {
        let message = '';
        if (this.messageInput) {
            message = this.messageInput.value.trim();
        }

        if (!message) {
            this.showNotification('Please enter a message', 'warning');
            return;
        }

        if (this.isStreaming) {
            this.showNotification('Please wait for the current conversation to finish', 'warning');
            return;
        }

        // Display the user message
        this.addMessage('user', message);

        // Clear the input box
        if (this.messageInput) {
            this.messageInput.value = '';
        }

        // Set sending state
        this.isStreaming = true;
        this.updateUI();

        try {
            if (this.currentMode === 'quick') {
                await this.sendQuickMessage(message);
            } else if (this.currentMode === 'stream') {
                await this.sendStreamMessage(message);
            }
        } catch (error) {
            console.error('Failed to send message:', error);
            this.addMessage('assistant', 'Sorry, an error occurred while sending the message: ' + error.message);
        } finally {
            this.isStreaming = false;
            this.updateUI();

            // If the current conversation was loaded from history, update the history entry
            if (this.isCurrentChatFromHistory && this.currentChatHistory.length > 0) {
                this.updateCurrentChatHistory();
                this.renderChatHistory(); // Update the conversation history list display
            }
        }
    }

    // Send a quick message (standard chat)
    async sendQuickMessage(message) {
        // Add a waiting prompt message
        const loadingMessage = this.addLoadingMessage('Thinking...');

        try {
            const response = await fetch(`${this.apiBaseUrl}/chat`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                },
                body: JSON.stringify({
                    Id: this.sessionId,
                    Question: message
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP error: ${response.status}`);
            }

            const data = await response.json();
            console.log('[sendQuickMessage] Response data:', JSON.stringify(data));

            // Remove the waiting prompt message
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }

            // Unified response format: check data.code or data.message to determine if the request succeeded
            if (data.code === 200 || data.message === 'success') {
                // data.data is the ChatResponse object
                const chatResponse = data.data;

                if (chatResponse && chatResponse.success) {
                    // Success: add the actual response message (display even if answer is empty)
                    const answer = chatResponse.answer || '(No reply content)';
                    this.addMessage('assistant', answer);
                } else if (chatResponse && chatResponse.errorMessage) {
                    // Business error
                    throw new Error(chatResponse.errorMessage);
                } else {
                    // Fallback: try to display any available content
                    const fallbackAnswer = chatResponse?.answer || chatResponse?.errorMessage || 'The service returned empty content';
                    this.addMessage('assistant', fallbackAnswer);
                }
            } else {
                // HTTP succeeded but business logic failed
                throw new Error(data.message || 'Request failed');
            }
        } catch (error) {
            // Also remove the waiting prompt message on error
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }
            throw error;
        }
    }

    // Send a streaming message
    async sendStreamMessage(message) {
        try {
            const response = await fetch(`${this.apiBaseUrl}/chat_stream`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                },
                body: JSON.stringify({
                    Id: this.sessionId,
                    Question: message
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP error: ${response.status}`);
            }

            // Create an assistant message element
            const assistantMessageElement = this.addMessage('assistant', '', true);
            let fullResponse = '';

            // Handle streaming response
            const reader = response.body.getReader();
            const decoder = new TextDecoder();
            let buffer = '';
            let currentEvent = '';

            try {
                while (true) {
                    const { done, value } = await reader.read();

                    if (done) {
                        // Stream ended; use the unified handler
                        this.handleStreamComplete(assistantMessageElement, fullResponse);
                        break;
                    }

                    // Decode data and add to buffer
                    buffer += decoder.decode(value, { stream: true });

                    // Split by lines and process
                    const lines = buffer.split('\n');
                    // Keep the last line (may be incomplete)
                    buffer = lines.pop() || '';

                    for (const line of lines) {
                        if (line.trim() === '') continue;

                        console.log('[SSE Debug] Received line:', line);

                        // Parse SSE format
                        if (line.startsWith('id:')) {
                            console.log('[SSE Debug] Parsed ID');
                            continue;
                        } else if (line.startsWith('event:')) {
                            // Compatible with both "event:message" and "event: message" formats
                            currentEvent = line.substring(6).trim();
                            console.log('[SSE Debug] Parsed event type:', currentEvent);
                            // Note: the backend uses the "message" event name; the actual type is in the JSON data
                            continue;
                        } else if (line.startsWith('data:')) {
                            // Compatible with both "data:xxx" and "data: xxx" formats
                            const rawData = line.substring(5).trim();
                            console.log('[SSE Debug] Parsed data, currentEvent:', currentEvent, ', rawData:', rawData);

                            // Compatible with legacy [DONE] marker
                            if (rawData === '[DONE]') {
                                // Stream end marker; convert content to Markdown rendering
                                this.handleStreamComplete(assistantMessageElement, fullResponse);
                                return;
                            }

                            // Handle SSE data
                            try {
                                // Try to parse as SseMessage JSON format
                                const sseMessage = JSON.parse(rawData);
                                console.log('[SSE Debug] JSON parsed successfully:', sseMessage);

                                if (sseMessage && typeof sseMessage.type === 'string') {
                                    if (sseMessage.type === 'content') {
                                        const content = sseMessage.data || '';
                                        fullResponse += content;
                                        console.log('[SSE Debug] Adding content:', content);

                                        // Real-time Markdown rendering
                                        if (assistantMessageElement) {
                                            const messageContent = assistantMessageElement.querySelector('.message-content');
                                            messageContent.innerHTML = this.renderMarkdown(fullResponse);
                                            // Highlight code blocks
                                            this.highlightCodeBlocks(messageContent);
                                            this.scrollToBottom();
                                        }
                                    } else if (sseMessage.type === 'done') {
                                        console.log('[SSE Debug] Received done marker; stream ended');
                                        this.handleStreamComplete(assistantMessageElement, fullResponse);
                                        return;
                                    } else if (sseMessage.type === 'error') {
                                        console.error('[SSE Debug] Received error:', sseMessage.data);
                                        if (assistantMessageElement) {
                                            const messageContent = assistantMessageElement.querySelector('.message-content');
                                            messageContent.innerHTML = this.renderMarkdown('Error: ' + (sseMessage.data || 'Unknown error'));
                                        }
                                        return;
                                    }
                                } else {
                                    // Not standard SseMessage format; try compatibility handling
                                    console.log('[SSE Debug] Non-standard format; attempting compatibility handling');
                                    fullResponse += rawData;
                                    if (assistantMessageElement) {
                                        const messageContent = assistantMessageElement.querySelector('.message-content');
                                        messageContent.innerHTML = this.renderMarkdown(fullResponse);
                                        this.highlightCodeBlocks(messageContent);
                                        this.scrollToBottom();
                                    }
                                }
                            } catch (e) {
                                // JSON parsing failed; try legacy format compatibility
                                console.log('[SSE Debug] JSON parsing failed; using compatibility mode:', e.message);
                                if (rawData === '') {
                                    fullResponse += '\n';
                                } else {
                                    fullResponse += rawData;
                                }

                                if (assistantMessageElement) {
                                    const messageContent = assistantMessageElement.querySelector('.message-content');
                                    messageContent.innerHTML = this.renderMarkdown(fullResponse);
                                    this.highlightCodeBlocks(messageContent);
                                    this.scrollToBottom();
                                }
                            }
                        }
                    }
                }
            } finally {
                reader.releaseLock();
            }
        } catch (error) {
            throw error;
        }
    }

    // Add a message to the chat interface
    addMessage(type, content, isStreaming = false, saveToHistory = true) {
        // Check if this is the first message; if so, remove the centered style
        const isFirstMessage = this.chatMessages && this.chatMessages.querySelectorAll('.message').length === 0;

        // Save the message to the current conversation history (if not streaming and save is required)
        if (!isStreaming && saveToHistory && content) {
            this.currentChatHistory.push({
                type: type,
                content: content,
                timestamp: new Date().toISOString()
            });
        }

        const messageDiv = document.createElement('div');
        messageDiv.className = `message ${type}${isStreaming ? ' streaming' : ''}`;

        // If it's an assistant message, add an avatar icon
        if (type === 'assistant') {
            const messageAvatar = document.createElement('div');
            messageAvatar.className = 'message-avatar';
            messageAvatar.innerHTML = `
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                    <path d="M12 2L15.09 8.26L22 9.27L17 14.14L18.18 21.02L12 17.77L5.82 21.02L7 14.14L2 9.27L8.91 8.26L12 2Z" fill="white"/>
                </svg>
            `;
            messageDiv.appendChild(messageAvatar);
        }

        // Create message content wrapper
        const messageContentWrapper = document.createElement('div');
        messageContentWrapper.className = 'message-content-wrapper';

        const messageContent = document.createElement('div');
        messageContent.className = 'message-content';

        // If it's an assistant message and not streaming, render with Markdown
        if (type === 'assistant' && !isStreaming) {
            messageContent.innerHTML = this.renderMarkdown(content);
            // Highlight code blocks
            this.highlightCodeBlocks(messageContent);
        } else {
            // User messages or streaming messages use plain text
            messageContent.textContent = content;
        }

        messageContentWrapper.appendChild(messageContent);
        messageDiv.appendChild(messageContentWrapper);

        if (this.chatMessages) {
            this.chatMessages.appendChild(messageDiv);

            // If this is the first message, remove the centered style and add an animation
            if (isFirstMessage && this.chatContainer) {
                this.chatContainer.classList.remove('centered');
                // Add animation class
                this.chatContainer.style.transition = 'all 0.5s ease';
            }

            this.scrollToBottom();
        }

        return messageDiv;
    }

    // Add a message with a loading animation
    addLoadingMessage(content) {
        const messageDiv = document.createElement('div');
        messageDiv.className = 'message assistant';

        // Add avatar icon
        const messageAvatar = document.createElement('div');
        messageAvatar.className = 'message-avatar';
        messageAvatar.innerHTML = `
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M12 2L15.09 8.26L22 9.27L17 14.14L18.18 21.02L12 17.77L5.82 21.02L7 14.14L2 9.27L8.91 8.26L12 2Z" fill="white"/>
            </svg>
        `;
        messageDiv.appendChild(messageAvatar);

        // Create message content wrapper
        const messageContentWrapper = document.createElement('div');
        messageContentWrapper.className = 'message-content-wrapper';

        const messageContent = document.createElement('div');
        messageContent.className = 'message-content loading-message-content';

        // Create text and animation container
        const textSpan = document.createElement('span');
        textSpan.textContent = content;

        // Create spinning animation icon
        const loadingIcon = document.createElement('span');
        loadingIcon.className = 'loading-spinner-icon';
        loadingIcon.innerHTML = `
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z" fill="currentColor" opacity="0.2"/>
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10c1.54 0 3-.36 4.28-1l-1.5-2.6C13.64 19.62 12.84 20 12 20c-4.41 0-8-3.59-8-8s3.59-8 8-8c.84 0 1.64.38 2.18 1l1.5-2.6C13 2.36 12.54 2 12 2z" fill="currentColor"/>
            </svg>
        `;

        messageContent.appendChild(textSpan);
        messageContent.appendChild(loadingIcon);
        messageContentWrapper.appendChild(messageContent);
        messageDiv.appendChild(messageContentWrapper);

        if (this.chatMessages) {
            this.chatMessages.appendChild(messageDiv);

            // If this is the first message, remove the centered style
            const isFirstMessage = this.chatMessages.querySelectorAll('.message').length === 1;
            if (isFirstMessage && this.chatContainer) {
                this.chatContainer.classList.remove('centered');
                this.chatContainer.style.transition = 'all 0.5s ease';
            }

            this.scrollToBottom();
        }

        return messageDiv;
    }

    // Check and set centered style
    checkAndSetCentered() {
        if (this.chatMessages && this.chatContainer) {
            const hasMessages = this.chatMessages.querySelectorAll('.message').length > 0;
            if (!hasMessages) {
                this.chatContainer.classList.add('centered');
            } else {
                this.chatContainer.classList.remove('centered');
            }
        }
    }

    // Scroll to bottom
    scrollToBottom() {
        if (this.chatMessages) {
            this.chatMessages.scrollTop = this.chatMessages.scrollHeight;
        }
    }

    // Handle streaming completion
    handleStreamComplete(assistantMessageElement, fullResponse) {
        if (assistantMessageElement) {
            assistantMessageElement.classList.remove('streaming');
            const messageContent = assistantMessageElement.querySelector('.message-content');
            if (messageContent) {
                messageContent.innerHTML = this.renderMarkdown(fullResponse);
                // Highlight code blocks
                this.highlightCodeBlocks(messageContent);
            }
        }
        // Save the streaming message to history
        if (fullResponse) {
            this.currentChatHistory.push({
                type: 'assistant',
                content: fullResponse,
                timestamp: new Date().toISOString()
            });
            // If the current conversation was loaded from history, update the history entry
            if (this.isCurrentChatFromHistory) {
                this.updateCurrentChatHistory();
                this.renderChatHistory();
            }
        }
    }

    // Show a notification
    showNotification(message, type = 'info') {
        // Create notification element
        const notification = document.createElement('div');
        notification.className = `notification ${type}`;
        notification.textContent = message;
        notification.style.cssText = `
            position: fixed;
            top: 20px;
            right: 20px;
            padding: 15px 20px;
            border-radius: 8px;
            color: white;
            font-weight: 500;
            z-index: 10000;
            animation: slideIn 0.3s ease;
            max-width: 300px;
        `;

        // Set color based on type (Google Material Design color palette)
        const colors = {
            info: '#1a73e8',
            success: '#34a853',
            warning: '#fbbc04',
            error: '#ea4335'
        };
        notification.style.backgroundColor = colors[type] || colors.info;

        // Add to page
        document.body.appendChild(notification);

        // Auto-remove after 3 seconds
        setTimeout(() => {
            notification.style.animation = 'slideOut 0.3s ease';
            setTimeout(() => {
                if (notification.parentNode) {
                    notification.parentNode.removeChild(notification);
                }
            }, 300);
        }, 3000);
    }

    // Handle file selection
    handleFileSelect(event) {
        const file = event.target.files[0];
        if (file) {
            // Validate file format
            if (!this.validateFileType(file)) {
                this.showNotification('Only TXT or Markdown (.md) files are supported', 'error');
                this.fileInput.value = '';
                return;
            }
            this.uploadFile(file);
        }
    }

    // Validate file type
    validateFileType(file) {
        const fileName = file.name.toLowerCase();
        const allowedExtensions = ['.txt', '.md', '.markdown'];
        return allowedExtensions.some(ext => fileName.endsWith(ext));
    }

    // Upload a file to the knowledge base
    async uploadFile(file) {
        // Validate file type again (double check)
        if (!this.validateFileType(file)) {
            this.showNotification('Only TXT or Markdown (.md) files are supported', 'error');
            return;
        }

        // Validate file size (limit to 50MB)
        const maxSize = 50 * 1024 * 1024;
        if (file.size > maxSize) {
            this.showNotification('File size cannot exceed 50MB', 'error');
            return;
        }

        // Lock the frontend and show the upload overlay
        this.isStreaming = true;
        this.updateUI();
        this.showUploadOverlay(true, file.name);

        try {
            // Create FormData
            const formData = new FormData();
            formData.append('file', file);

            // Send the upload request
            const response = await fetch(`${this.apiBaseUrl}/upload`, {
                method: 'POST',
                body: formData
            });

            if (!response.ok) {
                throw new Error(`HTTP error: ${response.status}`);
            }

            const data = await response.json();

            if ((data.code === 200 || data.message === 'success') && data.data) {
                // Display a success message in the chat interface
                const successMessage = `${file.name} uploaded to the knowledge base successfully`;
                this.addMessage('assistant', successMessage, false, true);
            } else {
                throw new Error(data.message || 'Upload failed');
            }
        } catch (error) {
            console.error('File upload failed:', error);
            this.showNotification('File upload failed: ' + error.message, 'error');
        } finally {
            // Clear the file input
            if (this.fileInput) {
                this.fileInput.value = '';
            }
            // Unlock the frontend
            this.isStreaming = false;
            this.showUploadOverlay(false);
            this.updateUI();
        }
    }

    // Format file size
    formatFileSize(bytes) {
        if (bytes === 0) return '0 Bytes';
        const k = 1024;
        const sizes = ['Bytes', 'KB', 'MB', 'GB'];
        const i = Math.floor(Math.log(bytes) / Math.log(k));
        return Math.round(bytes / Math.pow(k, i) * 100) / 100 + ' ' + sizes[i];
    }

    // Send an intelligent operations request (SSE streaming mode)
    async sendAIOpsRequest(loadingMessageElement, endpoint = '/ai_ops') {
        try {
            const response = await fetch(`${this.apiBaseUrl}${endpoint}`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                }
            });

            if (!response.ok) {
                throw new Error(`HTTP error: ${response.status}`);
            }

            let fullResponse = '';

            // Handle SSE streaming response
            const reader = response.body.getReader();
            const decoder = new TextDecoder();
            let buffer = '';
            let currentEvent = 'message'; // Default event type is message

            try {
                while (true) {
                    const { done, value } = await reader.read();

                    if (done) {
                        // Stream ended; update final content
                        if (fullResponse) {
                            console.log('AI Ops stream ended; updating final content, length:', fullResponse.length);
                            this.updateAIOpsMessage(loadingMessageElement, fullResponse, []);
                        }
                        break;
                    }

                    // Decode data and add to buffer
                    buffer += decoder.decode(value, { stream: true });

                    // Split by lines and process
                    const lines = buffer.split('\n');
                    // Keep the last line (may be incomplete)
                    buffer = lines.pop() || '';

                    for (const line of lines) {
                        if (line.trim() === '') continue;

                        console.log('[AI Ops SSE] Received line:', line);

                        // Parse SSE format
                        if (line.startsWith('id:')) {
                            continue;
                        } else if (line.startsWith('event:')) {
                            currentEvent = line.substring(6).trim();
                            console.log('[AI Ops SSE] Event type:', currentEvent);
                            continue;
                        } else if (line.startsWith('data:')) {
                            const rawData = line.substring(5).trim();
                            console.log('[AI Ops SSE] Data:', rawData, ', currentEvent:', currentEvent);

                            // Parse data that may contain multiple JSON objects
                            const processJsonMessages = (data) => {
                                const jsonPattern = /\{"type"\s*:\s*"[^"]+"\s*,\s*"data"\s*:\s*(?:"[^"]*"|null)\}/g;
                                const matches = data.match(jsonPattern);

                                if (matches && matches.length > 0) {
                                    console.log('[AI Ops SSE] Matched', matches.length, 'JSON objects');
                                    for (const jsonStr of matches) {
                                        try {
                                            const sseMessage = JSON.parse(jsonStr);
                                            if (sseMessage.type === 'content') {
                                                fullResponse += sseMessage.data || '';
                                            } else if (sseMessage.type === 'done') {
                                                console.log('AI Ops stream complete, final content length:', fullResponse.length);
                                                this.updateAIOpsMessage(loadingMessageElement, fullResponse, []);
                                                return true;
                                            } else if (sseMessage.type === 'error') {
                                                throw new Error(sseMessage.data || 'Intelligent operations analysis failed');
                                            }
                                        } catch (e) {
                                            if (e.message.includes('Intelligent operations')) throw e;
                                            console.log('[AI Ops SSE] Single JSON parse failed:', jsonStr);
                                        }
                                    }
                                    if (loadingMessageElement) {
                                        this.updateAIOpsStreamContent(loadingMessageElement, fullResponse);
                                    }
                                    return false;
                                }
                                return null;
                            };

                            const result = processJsonMessages(rawData);
                            if (result === true) {
                                return; // Stream ended
                            } else if (result === null) {
                                // No multiple JSON matched; try single JSON parsing
                                try {
                                    const sseMessage = JSON.parse(rawData);
                                    if (sseMessage && sseMessage.type) {
                                        if (sseMessage.type === 'content') {
                                            fullResponse += sseMessage.data || '';
                                            if (loadingMessageElement) {
                                                this.updateAIOpsStreamContent(loadingMessageElement, fullResponse);
                                            }
                                        } else if (sseMessage.type === 'done') {
                                            console.log('AI Ops stream complete, final content length:', fullResponse.length);
                                            this.updateAIOpsMessage(loadingMessageElement, fullResponse, []);
                                            return;
                                        } else if (sseMessage.type === 'error') {
                                            throw new Error(sseMessage.data || 'Intelligent operations analysis failed');
                                        }
                                    } else {
                                        fullResponse += rawData;
                                        if (loadingMessageElement) {
                                            this.updateAIOpsStreamContent(loadingMessageElement, fullResponse);
                                        }
                                    }
                                } catch (e) {
                                    if (e.message.includes('Intelligent operations')) throw e;
                                    // Not JSON format; append raw data directly
                                    fullResponse += rawData;
                                    if (loadingMessageElement) {
                                        this.updateAIOpsStreamContent(loadingMessageElement, fullResponse);
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                reader.releaseLock();
            }
        } catch (error) {
            throw error;
        }
    }

    // Update AI Ops streaming content (real-time display)
    updateAIOpsStreamContent(messageElement, content) {
        if (!messageElement) return;

        // Add the aiops-message class
        messageElement.classList.add('aiops-message');

        const messageContentWrapper = messageElement.querySelector('.message-content-wrapper');
        if (messageContentWrapper) {
            let messageContent = messageContentWrapper.querySelector('.message-content');
            if (!messageContent) {
                messageContent = document.createElement('div');
                messageContent.className = 'message-content';
                messageContentWrapper.appendChild(messageContent);
            }
            // During streaming, display as plain text
            messageContent.textContent = content;
            this.scrollToBottom();
        }
    }

    // Update AI Ops message (with collapsible details)
    updateAIOpsMessage(messageElement, response, details) {
        console.log('updateAIOpsMessage called');
        console.log('messageElement:', messageElement);
        console.log('response:', response);
        console.log('response length:', response ? response.length : 0);
        console.log('details:', details);

        if (!messageElement) {
            // If no message element was passed in, create a new message
            console.log('messageElement is null; creating new message');
            return this.addAIOpsMessage(response, details);
        }

        // Add aiops-message class
        messageElement.classList.add('aiops-message');

        // Get the message content wrapper
        const messageContentWrapper = messageElement.querySelector('.message-content-wrapper');
        if (!messageContentWrapper) {
            console.error('message-content-wrapper not found');
            return;
        }

        // Clear existing content (keep the message content container)
        const messageContent = messageContentWrapper.querySelector('.message-content');
        if (!messageContent) {
            console.error('message-content not found');
            return;
        }

        // Remove loading animation classes and content
        messageContent.classList.remove('loading-message-content');
        messageContent.textContent = '';

        // Remove loading icon (if present)
        const loadingIcon = messageContent.querySelector('.loading-spinner-icon');
        if (loadingIcon) {
            loadingIcon.remove();
        }

        // Details section (collapsible) - displayed first
        if (details && details.length > 0) {
            // Check if a details container already exists
            let detailsContainer = messageElement.querySelector('.aiops-details');
            if (!detailsContainer) {
                detailsContainer = document.createElement('div');
                detailsContainer.className = 'aiops-details';
                messageContentWrapper.insertBefore(detailsContainer, messageContent);
            } else {
                // Clear existing details
                detailsContainer.innerHTML = '';
            }

            const detailsToggle = document.createElement('div');
            detailsToggle.className = 'details-toggle';
            detailsToggle.innerHTML = `
                <svg class="toggle-icon" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                    <path d="M9 18L15 12L9 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
                </svg>
                <span>View detailed steps (${details.length})</span>
            `;

            const detailsContent = document.createElement('div');
            detailsContent.className = 'details-content';

            details.forEach((detail, index) => {
                const detailItem = document.createElement('div');
                detailItem.className = 'detail-item';
                detailItem.innerHTML = `<strong>Step ${index + 1}:</strong> ${this.escapeHtml(detail)}`;
                detailsContent.appendChild(detailItem);
            });

            // Click to toggle collapsed state
            detailsToggle.addEventListener('click', () => {
                detailsContent.classList.toggle('expanded');
                detailsToggle.classList.toggle('expanded');
            });

            detailsContainer.appendChild(detailsToggle);
            detailsContainer.appendChild(detailsContent);
        }

        // Update main response content (rendered with Markdown)
        console.log('Starting Markdown rendering');
        const renderedHtml = this.renderMarkdown(response);
        console.log('Markdown rendering complete, HTML length:', renderedHtml ? renderedHtml.length : 0);
        messageContent.innerHTML = renderedHtml;
        console.log('innerHTML set');
        // Highlight code blocks
        this.highlightCodeBlocks(messageContent);
        console.log('Code block highlighting complete');

        // Save to history
        this.currentChatHistory.push({
            type: 'assistant',
            content: response,
            timestamp: new Date().toISOString()
        });

        this.scrollToBottom();
        return messageElement;
    }

    // Add an AI Ops message (with collapsible details) - kept for compatibility
    addAIOpsMessage(response, details) {
        const messageDiv = document.createElement('div');
        messageDiv.className = 'message assistant aiops-message';

        // Add avatar icon
        const messageAvatar = document.createElement('div');
        messageAvatar.className = 'message-avatar';
        messageAvatar.innerHTML = `
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M12 2L15.09 8.26L22 9.27L17 14.14L18.18 21.02L12 17.77L5.82 21.02L7 14.14L2 9.27L8.91 8.26L12 2Z" fill="white"/>
            </svg>
        `;
        messageDiv.appendChild(messageAvatar);

        // Create message content wrapper
        const messageContentWrapper = document.createElement('div');
        messageContentWrapper.className = 'message-content-wrapper';

        // Details section (collapsible) - displayed first
        if (details && details.length > 0) {
            const detailsContainer = document.createElement('div');
            detailsContainer.className = 'aiops-details';

            const detailsToggle = document.createElement('div');
            detailsToggle.className = 'details-toggle';
            detailsToggle.innerHTML = `
                <svg class="toggle-icon" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                    <path d="M9 18L15 12L9 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
                </svg>
                <span>View detailed steps (${details.length})</span>
            `;

            const detailsContent = document.createElement('div');
            detailsContent.className = 'details-content';

            details.forEach((detail, index) => {
                const detailItem = document.createElement('div');
                detailItem.className = 'detail-item';
                detailItem.innerHTML = `<strong>Step ${index + 1}:</strong> ${this.escapeHtml(detail)}`;
                detailsContent.appendChild(detailItem);
            });

            // Click to toggle collapsed state
            detailsToggle.addEventListener('click', () => {
                detailsContent.classList.toggle('expanded');
                detailsToggle.classList.toggle('expanded');
            });

            detailsContainer.appendChild(detailsToggle);
            detailsContainer.appendChild(detailsContent);
            messageContentWrapper.appendChild(detailsContainer);
        }

        // Main response content - displayed after details (rendered with Markdown)
        const messageContent = document.createElement('div');
        messageContent.className = 'message-content';
        messageContent.innerHTML = this.renderMarkdown(response);
        // Highlight code blocks
        this.highlightCodeBlocks(messageContent);
        messageContentWrapper.appendChild(messageContent);
        messageDiv.appendChild(messageContentWrapper);

        if (this.chatMessages) {
            this.chatMessages.appendChild(messageDiv);
            this.scrollToBottom();
        }

        return messageDiv;
    }

    // HTML escape
    escapeHtml(text) {
        const div = document.createElement('div');
        div.textContent = text;
        return div.innerHTML;
    }

    // Trigger intelligent operations (called directly when the AI Ops button is clicked)
    async triggerAIOps() {
        if (this.isStreaming) {
            this.showNotification('Please wait for the current operation to finish', 'warning');
            return;
        }

        // Start a new chat
        this.newChat();

        // Add an "Analyzing..." message (with spinning animation)
        const loadingMessage = this.addLoadingMessage('Analyzing...');
        this.currentAIOpsMessage = loadingMessage; // Save message reference for later updates

        // Set sending state
        this.isStreaming = true;
        this.updateUI();

        try {
            await this.sendAIOpsRequest(loadingMessage);
        } catch (error) {
            console.error('Intelligent operations analysis failed:', error);
            // Update message to error info
            if (loadingMessage) {
                const messageContent = loadingMessage.querySelector('.message-content');
                if (messageContent) {
                    messageContent.textContent = 'Sorry, an error occurred during intelligent operations analysis: ' + error.message;
                }
            }
        } finally {
            this.isStreaming = false;
            this.currentAIOpsMessage = null;
            this.updateUI();
        }
    }

    async triggerDemoScenario(scenarioId) {
        if (this.isStreaming) {
            this.showNotification('Please wait for the current operation to finish', 'warning');
            return;
        }

        const scenarioNames = {
            'service-unavailable': 'Service Unavailable',
            'slow-response': 'Slow Response',
            'cpu-high': 'CPU High Usage',
            'memory-leak': 'Memory Leak / OOM Risk'
        };

        this.newChat();
        this.addMessage('user', `Run demo scenario: ${scenarioNames[scenarioId] || scenarioId}`);

        const loadingMessage = this.addLoadingMessage(`Running ${scenarioNames[scenarioId] || 'demo'} scenario...`);

        this.isStreaming = true;
        this.updateUI();

        try {
            await this.sendAIOpsRequest(loadingMessage, `/demo/ai_ops/${scenarioId}`);
        } catch (error) {
            console.error('Demo scenario failed:', error);
            if (loadingMessage) {
                const messageContent = loadingMessage.querySelector('.message-content');
                if (messageContent) {
                    messageContent.textContent = 'Sorry, the demo scenario failed: ' + error.message;
                }
            }
        } finally {
            this.isStreaming = false;
            this.currentAIOpsMessage = null;
            this.updateUI();
        }
    }

    // Show/hide the loading overlay
    showLoadingOverlay(show) {
        if (this.loadingOverlay) {
            if (show) {
                this.loadingOverlay.style.display = 'flex';
                // Update text for intelligent operations
                const loadingText = this.loadingOverlay.querySelector('.loading-text');
                const loadingSubtext = this.loadingOverlay.querySelector('.loading-subtext');
                if (loadingText) loadingText.textContent = 'Intelligent Ops analysis in progress, please wait...';
                if (loadingSubtext) loadingSubtext.textContent = 'Backend is processing, please be patient';
                // Prevent page scrolling
                document.body.style.overflow = 'hidden';
            } else {
                this.loadingOverlay.style.display = 'none';
                // Restore page scrolling
                document.body.style.overflow = '';
            }
        }
    }

    // Show/hide the upload overlay
    showUploadOverlay(show, fileName = '') {
        if (this.loadingOverlay) {
            if (show) {
                this.loadingOverlay.style.display = 'flex';
                // Update text for upload
                const loadingText = this.loadingOverlay.querySelector('.loading-text');
                const loadingSubtext = this.loadingOverlay.querySelector('.loading-subtext');
                if (loadingText) loadingText.textContent = 'Uploading file...';
                if (loadingSubtext) loadingSubtext.textContent = fileName ? `Uploading: ${fileName}` : 'Please wait';
                // Prevent page scrolling
                document.body.style.overflow = 'hidden';
            } else {
                this.loadingOverlay.style.display = 'none';
                // Restore page scrolling
                document.body.style.overflow = '';
            }
        }
    }
}

// Add CSS animations
const style = document.createElement('style');
style.textContent = `
    @keyframes slideIn {
        from {
            transform: translateX(100%);
            opacity: 0;
        }
        to {
            transform: translateX(0);
            opacity: 1;
        }
    }

    @keyframes slideOut {
        from {
            transform: translateX(0);
            opacity: 1;
        }
        to {
            transform: translateX(100%);
            opacity: 0;
        }
    }
`;
document.head.appendChild(style);

// Initialize the application
document.addEventListener('DOMContentLoaded', () => {
    new SuperBizAgentApp();
});
