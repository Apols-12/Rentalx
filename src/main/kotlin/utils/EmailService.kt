package com.apols.utils

import com.apols.config.EmailConfig
import jakarta.mail.Authenticator
import jakarta.mail.Message
import jakarta.mail.PasswordAuthentication
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import java.util.Calendar
import java.util.Properties

class EmailService {

    fun sendVerificationEmail(to: String, token: String) {
        val subject = "Verify Your Email - Real Estate Platform"
        val body = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <title>Email Verification</title>
                <style>
                    body { font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 600px; margin: 0 auto; padding: 20px; }
                    .container { background-color: #f9f9f9; padding: 30px; border-radius: 10px; }
                    .header { text-align: center; margin-bottom: 30px; }
                    .header h1 { color: #2c3e50; }
                    .content { margin-bottom: 30px; }
                    .button { display: inline-block; padding: 12px 24px; background-color: #3498db; color: white; text-decoration: none; border-radius: 5px; font-weight: bold; }
                    .footer { margin-top: 30px; font-size: 12px; color: #7f8c8d; text-align: center; }
                </style>
            </head>
            <body>
                <div class="container">
                    <div class="header">
                        <h1>Welcome to Real Estate Platform!</h1>
                    </div>
                    <div class="content">
                        <p>Thank you for registering. Please verify your email address by clicking the button below:</p>
                        <p style="text-align: center;">
                            <a href="http://localhost:8080/api/auth/verify-email?token=$token" class="button">
                                Verify Email Address
                            </a>
                        </p>
                        <p>If the button doesn't work, copy and paste this link in your browser:</p>
                        <p><code>http://localhost:8080/api/auth/verify-email?token=$token</code></p>
                        <p>This link will expire in 24 hours.</p>
                    </div>
                    <div class="footer">
                        <p>If you didn't create an account, please ignore this email.</p>
                        <p>&copy; ${Calendar.getInstance().get(Calendar.YEAR)} Real Estate Platform. All rights reserved.</p>
                    </div>
                </div>
            </body>
            </html>
        """.trimIndent()

        sendEmail(to, subject, body)
    }

    fun sendPasswordResetEmail(to: String, token: String) {
        val subject = "Reset Your Password - Real Estate Platform"
        val body = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <title>Password Reset</title>
                <style>
                    body { font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 600px; margin: 0 auto; padding: 20px; }
                    .container { background-color: #f9f9f9; padding: 30px; border-radius: 10px; }
                    .header { text-align: center; margin-bottom: 30px; }
                    .header h1 { color: #2c3e50; }
                    .content { margin-bottom: 30px; }
                    .button { display: inline-block; padding: 12px 24px; background-color: #e74c3c; color: white; text-decoration: none; border-radius: 5px; font-weight: bold; }
                    .footer { margin-top: 30px; font-size: 12px; color: #7f8c8d; text-align: center; }
                </style>
            </head>
            <body>
                <div class="container">
                    <div class="header">
                        <h1>Password Reset Request</h1>
                    </div>
                    <div class="content">
                        <p>You requested to reset your password. Click the button below to set a new password:</p>
                        <p style="text-align: center;">
                            <a href="http://localhost:8080/api/auth/reset-password?token=$token" class="button">
                                Reset Password
                            </a>
                        </p>
                        <p>If the button doesn't work, copy and paste this link in your browser:</p>
                        <p><code>http://localhost:8080/api/auth/reset-password?token=$token</code></p>
                        <p>This link will expire in 24 hours.</p>
                        <p>If you didn't request a password reset, please ignore this email.</p>
                    </div>
                    <div class="footer">
                        <p>&copy; ${Calendar.getInstance().get(Calendar.YEAR)} Real Estate Platform. All rights reserved.</p>
                    </div>
                </div>
            </body>
            </html>
        """.trimIndent()

        sendEmail(to, subject, body)
    }

    fun sendNotificationEmail(to: String, subject: String, message: String) {
        val body = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <title>$subject</title>
                <style>
                    body { font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 600px; margin: 0 auto; padding: 20px; }
                    .container { background-color: #f9f9f9; padding: 30px; border-radius: 10px; }
                    .header { text-align: center; margin-bottom: 30px; }
                    .header h1 { color: #2c3e50; }
                    .content { margin-bottom: 30px; }
                    .footer { margin-top: 30px; font-size: 12px; color: #7f8c8d; text-align: center; }
                </style>
            </head>
            <body>
                <div class="container">
                    <div class="header">
                        <h1>Real Estate Platform</h1>
                    </div>
                    <div class="content">
                        $message
                    </div>
                    <div class="footer">
                        <p>&copy; ${Calendar.getInstance().get(Calendar.YEAR)} Real Estate Platform. All rights reserved.</p>
                    </div>
                </div>
            </body>
            </html>
        """.trimIndent()

        sendEmail(to, subject, body)
    }

    private fun sendEmail(to: String, subject: String, body: String) {
        val props = Properties().apply {
            put("mail.smtp.auth", EmailConfig.smtpAuth.toString())
            put("mail.smtp.starttls.enable", EmailConfig.smtpStartTLS.toString())
            put("mail.smtp.host", EmailConfig.smtpHost)
            put("mail.smtp.port", EmailConfig.smtpPort.toString())
        }

        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication {
                return PasswordAuthentication(EmailConfig.smtpUser, EmailConfig.smtpPassword)
            }
        })

        try {
            val message = MimeMessage(session).apply {
                setFrom(InternetAddress(EmailConfig.smtpFrom, "Real Estate Platform"))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
                setSubject(subject)
                setContent(body, "text/html; charset=utf-8")
            }

            Transport.send(message)
            println("Email sent successfully to $to")
        } catch (e: Exception) {
            println("Failed to send email to $to: ${e.message}")
            // Log the error but don't fail the request
        }
    }
}
