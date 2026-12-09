import { useState } from "react";
import { Link } from "react-router-dom";
import { Check, Clock } from "lucide-react";
import { useNotifications } from "../context/NotificationContext";
import { useAuth } from "../context/AuthContext";
import { useToast } from "../context/ToastContext";
import { markReminderDone, snoozeReminder } from "../services/api";
import { emitDataUpdate } from "../hooks/useAutoRefresh";
import Avatar from "../components/Avatar";
import "../styles/LearnPage.css";
import "../styles/NotificationsPage.css";

function parseUtcTimestamp(value) {
  if (!value) return null;
  if (value instanceof Date) return value;
  const s = String(value).trim();
  if (!s) return null;
  const hasOffset = /[zZ]$|[+-]\d{2}:?\d{2}$/.test(s);
  const parsed = new Date(hasOffset ? s : `${s}Z`);
  return Number.isNaN(parsed.getTime()) ? new Date(s) : parsed;
}

function formatNotificationTime(value) {
  const date = parseUtcTimestamp(value);
  if (!date || Number.isNaN(date.getTime())) return "";

  const diffSeconds = Math.floor((Date.now() - date.getTime()) / 1000);
  let relative = "Just now";
  if (diffSeconds >= 60) {
    const minutes = Math.floor(diffSeconds / 60);
    if (minutes < 60) {
      relative = `${minutes} min ago`;
    } else {
      const hours = Math.floor(minutes / 60);
      if (hours < 24) {
        relative = `${hours} h ago`;
      } else {
        relative = `${Math.floor(hours / 24)} d ago`;
      }
    }
  }

  const localExact = date.toLocaleString("en-IN", {
    day: "2-digit",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  });

  return `${relative} · ${localExact}`;
}

function actionFor(item) {
  if (item.type === "RESOURCE_REQUEST" || item.type === "RESOURCE_WANTED") {
    return { to: "/upload", label: "Upload it" };
  }

  if (item.type === "REMINDER") {
    return { to: "/reminders", label: "View reminders" };
  }

  if (item.type === "GROUP_INVITE" || item.type === "GROUP_TASK") {
    return {
      to: item.groupId ? `/groups?group=${item.groupId}` : "/groups",
      label: item.groupId ? "Open group" : "Open groups",
    };
  }

  return null;
}

export default function NotificationsPage() {
  const { user } = useAuth();
  const toast = useToast();
  const { items, unreadCount, loading, refresh, markRead, markAllRead } =
    useNotifications();
  const [openSnoozeId, setOpenSnoozeId] = useState(null);
  const [busyId, setBusyId] = useState(null);

  async function handleReminderDone(e, item) {
    e.stopPropagation();
    if (!item.reminderId) return;
    try {
      setBusyId(item.id);
      await markReminderDone(item.reminderId);
      await refresh();
      emitDataUpdate(["reminders", "notifications"]);
      toast.success("Reminder marked done.");
    } catch (err) {
      toast.error(err.message || "Could not mark reminder as done.");
    } finally {
      setBusyId(null);
    }
  }

  async function handleReminderSnooze(e, item, preset) {
    e.stopPropagation();
    if (!item.reminderId) return;
    try {
      setBusyId(item.id);
      setOpenSnoozeId(null);
      await snoozeReminder(item.reminderId, { preset });
      await refresh();
      emitDataUpdate(["reminders", "notifications"]);
      toast.success("Reminder snoozed.");
    } catch (err) {
      toast.error(err.message || "Could not snooze reminder.");
    } finally {
      setBusyId(null);
    }
  }

  return (
    <main className="learn-page notifications-page">
      <section className="learn-heading">
        <div>
          <span className="learn-eyebrow">LATEST ACTIVITY</span>
          <h1>Notifications</h1>
          <p>
            {unreadCount > 0
              ? `You have ${unreadCount} unread ${unreadCount === 1 ? "notification" : "notifications"}.`
              : "You are all caught up."}
          </p>
        </div>

        {unreadCount > 0 && (
          <button
            type="button"
            className="notifications-markall"
            onClick={markAllRead}
          >
            Mark all as read
          </button>
        )}
      </section>

      <section className="learn-explorer notifications-card">
        {loading && !items.length && (
          <p className="learn-status-text">Loading notifications...</p>
        )}

        {!loading && !items.length && (
          <div className="learn-empty">
            <span>No notifications yet</span>
            <p>
              Reminders, group tasks, and resource requests will show up here.
            </p>

            <button
              type="button"
              className="notifications-refresh"
              onClick={refresh}
            >
              Refresh
            </button>
          </div>
        )}

        {items.length > 0 && (
          <ul className="notifications-list">
            {items.map((item) => {
              const action = actionFor(item);

              return (
                <li
                  key={item.id}
                  className={item.seen ? "" : "unread"}
                  onClick={() => !item.seen && markRead(item.id)}
                >
                  <span className="notifications-dot" aria-hidden="true" />
                  <Avatar
                    src={item.senderAvatarUrl || ""}
                    name={item.senderName || "D-Office"}
                    size={28}
                  />

                  <div className="notifications-body">
                    <div className="notifications-text">
                      <p>{item.message}</p>

                      <small>
                        {formatNotificationTime(item.createdAt)}
                        {!item.seen && " · New"}
                      </small>
                    </div>

                    <div className="notifications-actions-row">
                      {item.type === "REMINDER" && item.reminderId && (
                        <>
                          <button
                            type="button"
                            className="notifications-btn done"
                            disabled={busyId === item.id}
                            onClick={(e) => handleReminderDone(e, item)}
                          >
                            <Check size={14} />
                            Mark as done
                          </button>

                          <div className="notifications-snooze-wrap">
                            <button
                              type="button"
                              className="notifications-btn"
                              disabled={busyId === item.id}
                              onClick={(e) => {
                                e.stopPropagation();
                                setOpenSnoozeId((prev) =>
                                  prev === item.id ? null : item.id
                                );
                              }}
                            >
                              <Clock size={14} />
                              Snooze
                            </button>
                            {openSnoozeId === item.id && (
                              <div
                                className="notifications-snooze-menu"
                                onClick={(e) => e.stopPropagation()}
                              >
                                <button
                                  type="button"
                                  onClick={(e) => handleReminderSnooze(e, item, "10m")}
                                >
                                  10 minutes
                                </button>
                                <button
                                  type="button"
                                  onClick={(e) => handleReminderSnooze(e, item, "1h")}
                                >
                                  1 hour
                                </button>
                                <button
                                  type="button"
                                  onClick={(e) =>
                                    handleReminderSnooze(e, item, "tomorrow")
                                  }
                                >
                                  Tomorrow 9:00 AM
                                </button>
                              </div>
                            )}
                          </div>
                        </>
                      )}

                      {action && (
                        <Link
                          className="notifications-action"
                          to={action.to}
                          onClick={(event) => {
                            event.stopPropagation();
                            if (!item.seen) markRead(item.id);
                          }}
                        >
                          {action.label}
                        </Link>
                      )}
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </section>
    </main>
  );
}
