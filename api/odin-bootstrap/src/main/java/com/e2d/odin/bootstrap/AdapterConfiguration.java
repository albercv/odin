package com.e2d.odin.bootstrap;

import com.e2d.odin.adapter.filestore.FileSystemOriginalFileStore;
import com.e2d.odin.adapter.postgres.PostgresAccessKeyRepository;
import com.e2d.odin.adapter.postgres.PostgresAdminChatKeyRepository;
import com.e2d.odin.adapter.postgres.PostgresOAuthRepository;
import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.application.port.AdminChatKeyRepository;
import com.e2d.odin.adapter.postgres.PostgresAuditLog;
import com.e2d.odin.adapter.postgres.PostgresAuditReader;
import com.e2d.odin.adapter.postgres.PostgresAuditSettings;
import com.e2d.odin.adapter.web.security.RequestAuditContext;
import com.e2d.odin.application.port.AuditContext;
import com.e2d.odin.application.port.AuditLog;
import com.e2d.odin.application.port.AuditReader;
import com.e2d.odin.application.port.AuditSettingsRepository;
import com.e2d.odin.adapter.postgres.PostgresAccessLinkRepository;
import com.e2d.odin.adapter.postgres.PostgresAdminSessionRepository;
import com.e2d.odin.adapter.postgres.PostgresDeliveryMeter;
import com.e2d.odin.adapter.postgres.PostgresCaseFileRepository;
import com.e2d.odin.adapter.postgres.PostgresDocumentContextRepository;
import com.e2d.odin.adapter.postgres.PostgresDocumentLinkRepository;
import com.e2d.odin.adapter.postgres.PostgresDocumentLinkReview;
import com.e2d.odin.adapter.postgres.PostgresIntakeRepository;
import com.e2d.odin.adapter.postgres.PostgresDocumentRepository;
import com.e2d.odin.adapter.postgres.PostgresKnowledgeCardRepository;
import com.e2d.odin.adapter.postgres.PostgresKnowledgeSearch;
import com.e2d.odin.adapter.postgres.PostgresMembershipRepository;
import com.e2d.odin.adapter.postgres.PostgresOrganizationRepository;
import com.e2d.odin.adapter.postgres.PostgresProjectMemberRepository;
import com.e2d.odin.adapter.postgres.PostgresQuestionLog;
import com.e2d.odin.adapter.postgres.PostgresTaggingRepository;
import com.e2d.odin.adapter.postgres.PostgresTopicRepository;
import com.e2d.odin.adapter.postgres.PostgresUsageStatistics;
import com.e2d.odin.adapter.postgres.PostgresUserRepository;
import com.e2d.odin.adapter.postgres.ScopedTransactions;
import com.e2d.odin.adapter.readers.MagicBytesFormatDetector;
import com.e2d.odin.adapter.readers.PdfBoxTextReader;
import com.e2d.odin.adapter.readers.PlainTextReader;
import com.e2d.odin.adapter.readers.PoiDocxTextReader;
import com.e2d.odin.adapter.readers.SpreadsheetTextReader;
import com.e2d.odin.application.port.AccessKeyRepository;
import com.e2d.odin.application.port.AccessLinkRepository;
import com.e2d.odin.application.port.AdminSessionRepository;
import com.e2d.odin.application.port.DeliveryMeter;
import com.e2d.odin.application.port.DocumentFormatDetector;
import com.e2d.odin.application.port.CaseFileRepository;
import com.e2d.odin.application.port.DocumentContextRepository;
import com.e2d.odin.application.port.DocumentLinkRepository;
import com.e2d.odin.application.port.DocumentLinkReview;
import com.e2d.odin.application.port.IntakeRepository;
import com.e2d.odin.application.port.DocumentRepository;
import com.e2d.odin.application.port.DocumentTextReader;
import com.e2d.odin.application.port.IdGenerator;
import com.e2d.odin.application.port.KnowledgeCardRepository;
import com.e2d.odin.application.port.KnowledgeSearch;
import com.e2d.odin.application.port.MembershipRepository;
import com.e2d.odin.application.port.OrganizationRepository;
import com.e2d.odin.application.port.OriginalFileStore;
import com.e2d.odin.application.port.PasswordHasher;
import com.e2d.odin.application.port.PersonCodeGenerator;
import com.e2d.odin.application.port.ProjectMemberRepository;
import com.e2d.odin.application.port.QuestionLog;
import com.e2d.odin.application.port.SecretHasher;
import com.e2d.odin.application.port.TaggingRepository;
import com.e2d.odin.application.port.TokenGenerator;
import com.e2d.odin.application.port.TopicRepository;
import com.e2d.odin.application.port.UsageStatistics;
import com.e2d.odin.application.port.UserRepository;
import java.nio.file.Path;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AdapterConfiguration {

    @Bean
    @DependsOnDatabaseInitialization
    ScopedTransactions scopedTransactions(DataSource dataSource) {
        DatabaseRoleGuard.check(dataSource);
        return new ScopedTransactions(dataSource);
    }

    @Bean
    AuditContext auditContext() {
        return new RequestAuditContext();
    }

    @Bean
    AuditLog auditLog(DataSource dataSource, AuditContext context, ScopedTransactions tx) {
        return new PostgresAuditLog(dataSource, context);
    }

    @Bean
    AuditReader auditReader(ScopedTransactions tx) {
        return new PostgresAuditReader(tx);
    }

    @Bean
    AuditSettingsRepository auditSettingsRepository(ScopedTransactions tx) {
        return new PostgresAuditSettings(tx);
    }

    @Bean
    OrganizationRepository organizationRepository(ScopedTransactions tx) {
        return new PostgresOrganizationRepository(tx);
    }

    @Bean
    UserRepository userRepository(ScopedTransactions tx) {
        return new PostgresUserRepository(tx);
    }

    @Bean
    MembershipRepository membershipRepository(ScopedTransactions tx) {
        return new PostgresMembershipRepository(tx);
    }

    @Bean
    ProjectMemberRepository projectMemberRepository(ScopedTransactions tx) {
        return new PostgresProjectMemberRepository(tx);
    }

    @Bean
    AdminChatKeyRepository adminChatKeyRepository(ScopedTransactions tx) {
        return new PostgresAdminChatKeyRepository(tx);
    }

    @Bean
    OAuthRepository oauthRepository(ScopedTransactions tx) {
        return new PostgresOAuthRepository(tx);
    }

    @Bean
    AccessKeyRepository accessKeyRepository(ScopedTransactions tx) {
        return new PostgresAccessKeyRepository(tx);
    }

    @Bean
    AdminSessionRepository adminSessionRepository(ScopedTransactions tx) {
        return new PostgresAdminSessionRepository(tx);
    }

    @Bean
    DocumentRepository documentRepository(ScopedTransactions tx) {
        return new PostgresDocumentRepository(tx);
    }

    @Bean
    AccessLinkRepository accessLinkRepository(ScopedTransactions tx) {
        return new PostgresAccessLinkRepository(tx);
    }

    @Bean
    CaseFileRepository caseFileRepository(ScopedTransactions tx) {
        return new PostgresCaseFileRepository(tx);
    }

    @Bean
    IntakeRepository intakeRepository(ScopedTransactions tx) {
        return new PostgresIntakeRepository(tx);
    }

    @Bean
    KnowledgeCardRepository knowledgeCardRepository(ScopedTransactions tx) {
        return new PostgresKnowledgeCardRepository(tx);
    }

    @Bean
    KnowledgeSearch knowledgeSearch(ScopedTransactions tx) {
        return new PostgresKnowledgeSearch(tx);
    }

    @Bean
    QuestionLog questionLog(ScopedTransactions tx) {
        return new PostgresQuestionLog(tx);
    }

    @Bean
    TopicRepository topicRepository(ScopedTransactions tx) {
        return new PostgresTopicRepository(tx);
    }

    @Bean
    DocumentContextRepository documentContextRepository(ScopedTransactions tx) {
        return new PostgresDocumentContextRepository(tx);
    }

    @Bean
    DocumentLinkRepository documentLinkRepository(ScopedTransactions tx) {
        return new PostgresDocumentLinkRepository(tx);
    }

    @Bean
    DocumentLinkReview documentLinkReview(ScopedTransactions tx) {
        return new PostgresDocumentLinkReview(tx);
    }

    @Bean
    TaggingRepository taggingRepository(ScopedTransactions tx) {
        return new PostgresTaggingRepository(tx);
    }

    @Bean
    UsageStatistics usageStatistics(ScopedTransactions tx) {
        return new PostgresUsageStatistics(tx);
    }

    @Bean
    DeliveryMeter deliveryMeter(ScopedTransactions tx, @Value("${odin.timezone:Europe/Madrid}") ZoneId zone) {
        return new PostgresDeliveryMeter(tx, zone);
    }

    @Bean
    OriginalFileStore originalFileStore(@Value("${odin.originals-dir}") Path root) {
        return new FileSystemOriginalFileStore(root);
    }

    @Bean
    DocumentFormatDetector documentFormatDetector() {
        return new MagicBytesFormatDetector();
    }

    @Bean
    DocumentTextReader pdfReader() {
        return new PdfBoxTextReader();
    }

    @Bean
    DocumentTextReader docxReader() {
        return new PoiDocxTextReader();
    }

    @Bean
    DocumentTextReader spreadsheetReader() {
        return new SpreadsheetTextReader();
    }

    @Bean
    DocumentTextReader plainTextReader() {
        return new PlainTextReader();
    }

    @Bean
    SecretHasher secretHasher() {
        return new Sha256SecretHasher();
    }

    @Bean
    PasswordHasher passwordHasher() {
        return new BcryptPasswordHasher();
    }

    @Bean
    TokenGenerator tokenGenerator() {
        return new SecureRandomTokenGenerator();
    }

    @Bean
    PersonCodeGenerator personCodeGenerator() {
        return new SecureRandomPersonCodeGenerator();
    }

    @Bean
    IdGenerator idGenerator() {
        return new RandomUuidGenerator();
    }
}
