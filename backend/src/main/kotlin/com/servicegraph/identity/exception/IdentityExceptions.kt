package com.servicegraph.identity.exception

class InitialSetupAlreadyCompletedException : RuntimeException("Initial account setup has already been completed")

class UsernameAlreadyExistsException(username: String) : RuntimeException("Username '$username' already exists")

class LocalUserNotFoundException(userId: String) : RuntimeException("User '$userId' was not found")

class InvalidCredentialsException : RuntimeException("Invalid username or password")
