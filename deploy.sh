#!/bin/bash

# Deployment script for Local Platform

set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# Configuration
APP_NAME="local-platform"
DOCKER_COMPOSE_FILE="docker/docker-compose.yml"
ENV_FILE=".env"

# Print colored message
print_message() {
    echo -e "${GREEN}[$(date '+%Y-%m-%d %H:%M:%S')] $1${NC}"
}

print_error() {
    echo -e "${RED}[$(date '+%Y-%m-%d %H:%M:%S')] ERROR: $1${NC}"
}

print_warning() {
    echo -e "${YELLOW}[$(date '+%Y-%m-%d %H:%M:%S')] WARNING: $1${NC}"
}

# Check if required commands are available
check_requirements() {
    print_message "Checking requirements..."

    if ! command -v docker &> /dev/null; then
        print_error "Docker is not installed"
        exit 1
    fi

    if ! command -v docker-compose &> /dev/null; then
        print_error "Docker Compose is not installed"
        exit 1
    fi

    if ! command -v git &> /dev/null; then
        print_error "Git is not installed"
        exit 1
    fi
}

# Load environment variables
load_env() {
    if [ -f "$ENV_FILE" ]; then
        print_message "Loading environment variables from $ENV_FILE"
        export $(grep -v '^#' $ENV_FILE | xargs)
    else
        print_warning "No .env file found, using system environment variables"
    fi
}

# Build the application
build_app() {
    print_message "Building application..."

    # Clean and build
    ./gradlew clean build

    if [ $? -ne 0 ]; then
        print_error "Build failed"
        exit 1
    fi

    print_message "Build completed successfully"
}

# Build Docker images
build_docker() {
    print_message "Building Docker images..."

    docker-compose -f $DOCKER_COMPOSE_FILE build

    if [ $? -ne 0 ]; then
        print_error "Docker build failed"
        exit 1
    fi

    print_message "Docker images built successfully"
}

# Start the application
start_app() {
    print_message "Starting application..."

    docker-compose -f $DOCKER_COMPOSE_FILE up -d

    if [ $? -ne 0 ]; then
        print_error "Failed to start application"
        exit 1
    fi

    print_message "Application started successfully"

    # Show container status
    sleep 5
    docker-compose -f $DOCKER_COMPOSE_FILE ps
}

# Stop the application
stop_app() {
    print_message "Stopping application..."

    docker-compose -f $DOCKER_COMPOSE_FILE down

    if [ $? -ne 0 ]; then
        print_error "Failed to stop application"
        exit 1
    fi

    print_message "Application stopped successfully"
}

# Restart the application
restart_app() {
    print_message "Restarting application..."

    docker-compose -f $DOCKER_COMPOSE_FILE restart

    if [ $? -ne 0 ]; then
        print_error "Failed to restart application"
        exit 1
    fi

    print_message "Application restarted successfully"
}

# Show logs
show_logs() {
    print_message "Showing logs..."

    docker-compose -f $DOCKER_COMPOSE_FILE logs -f
}

# Show status
show_status() {
    print_message "Application status:"

    docker-compose -f $DOCKER_COMPOSE_FILE ps

    print_message "\nContainer logs:"
    docker-compose -f $DOCKER_COMPOSE_FILE logs --tail=10
}

# Backup database
backup_database() {
    print_message "Backing up database..."

    BACKUP_DIR="backups"
    BACKUP_FILE="$BACKUP_DIR/backup_$(date '+%Y%m%d_%H%M%S').sql"

    mkdir -p $BACKUP_DIR

    docker-compose -f $DOCKER_COMPOSE_FILE exec -T postgres pg_dump -U postgres localplatform > $BACKUP_FILE

    if [ $? -ne 0 ]; then
        print_error "Database backup failed"
        exit 1
    fi

    print_message "Database backup saved to $BACKUP_FILE"
}

# Restore database
restore_database() {
    if [ -z "$1" ]; then
        print_error "Please specify backup file to restore"
        exit 1
    fi

    BACKUP_FILE=$1

    if [ ! -f "$BACKUP_FILE" ]; then
        print_error "Backup file not found: $BACKUP_FILE"
        exit 1
    fi

    print_message "Restoring database from $BACKUP_FILE..."

    # Stop application first
    stop_app

    # Start only postgres
    docker-compose -f $DOCKER_COMPOSE_FILE up -d postgres

    # Wait for postgres to be ready
    sleep 10

    # Restore database
    docker-compose -f $DOCKER_COMPOSE_FILE exec -T postgres psql -U postgres -d postgres -c "DROP DATABASE IF EXISTS localplatform;"
    docker-compose -f $DOCKER_COMPOSE_FILE exec -T postgres psql -U postgres -d postgres -c "CREATE DATABASE localplatform;"
    docker-compose -f $DOCKER_COMPOSE_FILE exec -T postgres psql -U postgres localplatform < $BACKUP_FILE

    if [ $? -ne 0 ]; then
        print_error "Database restore failed"
        exit 1
    fi

    # Start application
    start_app

    print_message "Database restored successfully from $BACKUP_FILE"
}

# Update application
update_app() {
    print_message "Updating application..."

    # Pull latest changes
    git pull

    if [ $? -ne 0 ]; then
        print_error "Failed to pull latest changes"
        exit 1
    fi

    # Rebuild and restart
    build_app
    build_docker
    restart_app

    print_message "Application updated successfully"
}

# Show usage
show_usage() {
    echo "Usage: $0 {start|stop|restart|build|deploy|logs|status|backup|restore|update|help}"
    echo ""
    echo "Commands:"
    echo "  start     - Start the application"
    echo "  stop      - Stop the application"
    echo "  restart   - Restart the application"
    echo "  build     - Build the application"
    echo "  deploy    - Build and start the application"
    echo "  logs      - Show application logs"
    echo "  status    - Show application status"
    echo "  backup    - Backup the database"
    echo "  restore   - Restore the database from backup"
    echo "  update    - Update the application"
    echo "  help      - Show this help message"
    echo ""
}

# Main script
main() {
    check_requirements
    load_env

    case "$1" in
        start)
            start_app
            ;;
        stop)
            stop_app
            ;;
        restart)
            restart_app
            ;;
        build)
            build_app
            build_docker
            ;;
        deploy)
            build_app
            build_docker
            start_app
            ;;
        logs)
            show_logs
            ;;
        status)
            show_status
            ;;
        backup)
            backup_database
            ;;
        restore)
            restore_database "$2"
            ;;
        update)
            update_app
            ;;
        help|--help|-h)
            show_usage
            ;;
        *)
            print_error "Unknown command: $1"
            show_usage
            exit 1
            ;;
    esac
}

# Run main function with arguments
main "$@"
