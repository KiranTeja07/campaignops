import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, switchMap, timer } from 'rxjs';

import { NotificationView } from './models';

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly http = inject(HttpClient);

  /** Unread count, polled every {@code periodMs}; errors yield 0 so a blip never breaks the header. */
  unreadCount$(periodMs = 15000): Observable<number> {
    return timer(0, periodMs).pipe(
      switchMap(() =>
        this.http.get<{ count: number }>('/api/notifications/unread-count').pipe(
          map((r) => r.count),
          catchError(() => of(0)),
        ),
      ),
    );
  }

  list(limit = 15): Observable<NotificationView[]> {
    return this.http.get<NotificationView[]>('/api/notifications', { params: { limit } });
  }

  markRead(id: number): Observable<void> {
    return this.http.post<void>(`/api/notifications/${id}/read`, {});
  }

  markAllRead(): Observable<{ updated: number }> {
    return this.http.post<{ updated: number }>('/api/notifications/read-all', {});
  }
}
