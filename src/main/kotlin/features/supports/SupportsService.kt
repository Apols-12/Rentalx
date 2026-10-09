package com.apols.features.supports

import com.apols.database.DatabaseFactory.dbQuery
import com.apols.database.models.SupportTickets
import com.apols.database.models.TicketReplies
import com.apols.database.models.Users
import com.apols.features.auth.SupportTicket
import com.apols.features.auth.SupportTicketCreate
import com.apols.features.auth.TicketReply
import com.apols.features.auth.TicketReplyCreate
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDateTime


class SupportsService {
    // Support ticket methods

    suspend fun createSupportTicket(ticket: SupportTicketCreate, id: Int): String = dbQuery {
        SupportTickets.insert {
            it[userId] = id
            it[title] = ticket.title
            it[description] = ticket.description
            it[status] = ticket.status
        }[SupportTickets.id].toString()
    }

    suspend fun getSupportTicketsByUser(userId: Int): List<SupportTicket> = dbQuery {
        (SupportTickets innerJoin Users)
            .selectAll().where { SupportTickets.userId eq userId }
            .orderBy(SupportTickets.createdAt, SortOrder.DESC)
            .map { rowToSupportTicket(it) }
    }

    suspend fun getAllSupportTickets(): List<SupportTicket> = dbQuery {
        try {
            (SupportTickets innerJoin Users)
                .selectAll()
                .orderBy(SupportTickets.createdAt, SortOrder.DESC)
                .map { rowToSupportTicket(it) }

        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    suspend fun getSupportTicketById(ticketId: Int): SupportTicket? = dbQuery {
        (SupportTickets innerJoin Users)
            .selectAll().where { SupportTickets.id eq ticketId }
            .singleOrNull()?.let { row ->
                val replies = (TicketReplies innerJoin Users)
                    .selectAll().where { TicketReplies.ticketId eq ticketId }
                    .orderBy(TicketReplies.createdAt)
                    .map { rowToTicketReply(it) }

                rowToSupportTicket(row).copy(replies = replies)
            }
    }

    suspend fun addTicketReply(reply: TicketReplyCreate): String = dbQuery {
        TicketReplies.insert {
            it[ticketId] = reply.ticketId
            it[userId] = reply.userId
            it[message] = reply.message
            it[isAdminReply] = reply.isAdminReply
        }[TicketReplies.id].toString()
    }

    suspend fun updateTicketStatus(ticketId: Int, status: String) = dbQuery {
        SupportTickets.update({ SupportTickets.id eq ticketId }) {
            it[SupportTickets.status] = status
            it[SupportTickets.updatedAt] = LocalDateTime.now()
        }
    }

    private fun rowToSupportTicket(row: ResultRow): SupportTicket = SupportTicket(
        id = row[SupportTickets.id].value,
        userId = row[SupportTickets.userId],
        title = row[SupportTickets.title],
        description = row[SupportTickets.description],
        status = row[SupportTickets.status],
        createdAt = row[SupportTickets.createdAt].toString(),
        updatedAt = row[SupportTickets.updatedAt].toString(),
        userName = row[Users.firstName] + " " + row[Users.lastName]
    )

    private fun rowToTicketReply(row: ResultRow): TicketReply = TicketReply(
        id = row[TicketReplies.id].value,
        ticketId = row[TicketReplies.ticketId].value,
        userId = row[TicketReplies.userId],
        message = row[TicketReplies.message],
        isAdminReply = row[TicketReplies.isAdminReply],
        createdAt = row[TicketReplies.createdAt].toString(),
        userName = row[Users.firstName] + " " + row[Users.lastName]
    )
}