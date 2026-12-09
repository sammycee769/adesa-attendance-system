import { useEffect, useState } from 'react';
import { subscribeToActionFeedback } from '../api/action-feedback';

export function ActionFeedback() {
  const [pending, setPending] = useState(0);
  const [showProgress, setShowProgress] = useState(false);
  const [notice, setNotice] = useState<{ message: string; failed?: boolean } | null>(null);
  const hasPending = pending > 0;

  useEffect(() => subscribeToActionFeedback(event => {
    if (event.state === 'pending') {
      setPending(count => count + 1);
      setNotice(null);
    } else {
      setPending(count => Math.max(0, count - 1));
      if (event.message) setNotice({ message: event.message, failed: event.failed });
    }
  }), []);

  useEffect(() => {
    if (!hasPending) {
      setShowProgress(false);
      return;
    }
    const timer = window.setTimeout(() => setShowProgress(true), 200);
    return () => window.clearTimeout(timer);
  }, [hasPending]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), notice.failed ? 8000 : 5000);
    return () => window.clearTimeout(timer);
  }, [notice]);

  return (
    <div className="action-feedback" role="status" aria-live="polite">
      {hasPending && showProgress && <p className="action-feedback-message">Working…</p>}
      {notice && (
        <p className={`action-feedback-message ${notice.failed ? 'banner-error' : 'banner-success'}`}>
          {notice.message}
        </p>
      )}
    </div>
  );
}
