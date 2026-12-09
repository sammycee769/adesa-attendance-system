type ActionFeedbackEvent =
  | { state: 'pending' }
  | { state: 'finished'; message?: string; failed?: boolean };

const listeners = new Set<(event: ActionFeedbackEvent) => void>();

export function subscribeToActionFeedback(listener: (event: ActionFeedbackEvent) => void): () => void {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

export async function withActionFeedback<T>(
  action: () => Promise<T>,
  messages = { success: 'Action completed.', failure: 'Action could not be completed.' },
): Promise<T> {
  listeners.forEach(listener => listener({ state: 'pending' }));
  try {
    const result = await action();
    listeners.forEach(listener => listener({ state: 'finished', message: messages.success }));
    return result;
  } catch (error) {
    const aborted = error instanceof Error && error.name === 'AbortError';
    listeners.forEach(listener => listener({
      state: 'finished',
      ...(aborted ? {} : { message: messages.failure, failed: true }),
    }));
    throw error;
  }
}
