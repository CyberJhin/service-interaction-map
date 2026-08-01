package com.servicegraph.catalog.savedmap.repository

import com.servicegraph.catalog.savedmap.model.SavedMapAuditEvent
import com.servicegraph.catalog.savedmap.model.SavedMapVersion
import com.servicegraph.catalog.savedmap.model.UserNotification
import java.time.Instant

interface SavedMapCollaborationRepository {
    fun saveVersion(version: SavedMapVersion)
    fun versions(savedMapId: String): List<SavedMapVersion>
    fun version(savedMapId: String, version: Long): SavedMapVersion?
    fun saveEvent(event: SavedMapAuditEvent)
    fun events(savedMapId: String, limit: Int = 100): List<SavedMapAuditEvent>
    fun notifyCatalogParticipants(event: SavedMapAuditEvent, type: String, title: String, message: String)
    fun notifications(userId: String, unreadOnly: Boolean, limit: Int): List<UserNotification>
    fun unreadCount(userId: String): Int
    fun markNotificationRead(userId: String, notificationId: String, readAt: Instant): Boolean
    fun markAllNotificationsRead(userId: String, readAt: Instant): Int
}
