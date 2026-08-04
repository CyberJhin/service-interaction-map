package com.servicegraph.catalog.savedmap.controller

import com.servicegraph.catalog.savedmap.dto.NotificationInboxResponse
import com.servicegraph.catalog.savedmap.dto.toResponse
import com.servicegraph.catalog.savedmap.service.SavedMapCollaborationService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController(private val collaboration: SavedMapCollaborationService) {
    @GetMapping
    fun inbox(
        @RequestParam(defaultValue = "false") unreadOnly: Boolean,
        @RequestParam(defaultValue = "30") limit: Int,
    ): NotificationInboxResponse {
        val (items, unreadCount) = collaboration.notifications(unreadOnly, limit)
        return NotificationInboxResponse(items.map { it.toResponse() }, unreadCount)
    }

    @PostMapping("/{notificationId}/read")
    fun markRead(@PathVariable notificationId: String): ResponseEntity<Void> {
        collaboration.markRead(notificationId)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/read-all")
    fun markAllRead(): ResponseEntity<Void> {
        collaboration.markAllRead()
        return ResponseEntity.noContent().build()
    }
}
