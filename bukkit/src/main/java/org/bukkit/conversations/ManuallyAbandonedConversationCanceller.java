package org.bukkit.conversations;

/**
 * The ManuallyAbandonedConversationCanceller is only used as part of a {@link
 * ConversationAbandonedEvent} to indicate that the conversation was manually
 * abandoned by programmatically calling the abandon() method on it.
 */
public class ManuallyAbandonedConversationCanceller implements ConversationCanceller {
    @Override
    public void setConversation(Conversation conversation) {
        // This marker is created only after Conversation.abandon() has already been called.
    }

    @Override
    public boolean cancelBasedOnInput(ConversationContext context, String input) {
        return false;
    }

    @Override
    public ConversationCanceller clone() {
        return new ManuallyAbandonedConversationCanceller();
    }
}
