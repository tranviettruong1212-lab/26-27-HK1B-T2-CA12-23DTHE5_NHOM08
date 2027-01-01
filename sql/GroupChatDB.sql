-- DB01 | SQL Server 2022 | Run the entire script in SSMS or sqlcmd -b.
USE [master];
GO
IF DB_ID(N'GroupChatDB') IS NULL
    EXEC(N'CREATE DATABASE [GroupChatDB] COLLATE Latin1_General_100_CI_AS_SC');
GO
USE [GroupChatDB];
GO
SET XACT_ABORT ON;
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;
IF DB_NAME() <> N'GroupChatDB' THROW 51000, 'Wrong database', 1;

BEGIN TRY
    BEGIN TRANSACTION;
    DECLARE @lock int;
    EXEC @lock = sys.sp_getapplock @Resource = 'GroupChatDB.DB01', @LockMode = 'Exclusive',
        @LockOwner = 'Transaction', @LockTimeout = 10000;
    IF @lock < 0 THROW 51001, 'DB01 lock failed', 1;

    DECLARE @tables int = (SELECT COUNT(*) FROM sys.tables
        WHERE schema_id = SCHEMA_ID('dbo') AND name IN
        ('Users','Rooms','RoomMembers','Messages','Attachments','RoomInvites','ModerationLogs'));
    IF @tables = 7 AND EXISTS (SELECT 1 FROM sys.extended_properties
        WHERE class = 0 AND name = 'GroupChatDB.DB01' AND value = N'1')
    BEGIN
        COMMIT;
        PRINT 'DB01 already installed; no changes';
        RETURN;
    END;
    IF @tables > 0 THROW 51002, 'Existing or incomplete schema; inspect before installing DB01', 1;

    CREATE TABLE dbo.Users (
        UserID int IDENTITY PRIMARY KEY,
        UserName nvarchar(40) COLLATE Latin1_General_100_BIN2 NOT NULL UNIQUE,
        PasswordHash varchar(69) NOT NULL,
        CreatedAt datetime2(3) NOT NULL DEFAULT SYSUTCDATETIME(),
        CHECK (LEN(TRIM(UserName)) > 0),
        CHECK (DATALENGTH(PasswordHash) = 69 AND SUBSTRING(PasswordHash,23,3) = '==:'
            AND RIGHT(PasswordHash,1) = '=' AND PasswordHash COLLATE Latin1_General_100_BIN2 NOT LIKE '%[^A-Za-z0-9+/=:]%')
    );

    CREATE TABLE dbo.Rooms (
        RoomID int IDENTITY PRIMARY KEY,
        RoomName nvarchar(80) COLLATE Latin1_General_100_CI_AS_SC NOT NULL UNIQUE,
        OwnerID int NULL REFERENCES dbo.Users(UserID),
        IsLegacy bit NOT NULL DEFAULT 0,
        PasswordHash varchar(69) NULL,
        CreatedAt datetime2(3) NOT NULL DEFAULT SYSUTCDATETIME(),
        CHECK (LEN(TRIM(RoomName)) > 0),
        CHECK (OwnerID IS NOT NULL OR IsLegacy = 1),
        CHECK (PasswordHash IS NULL OR (DATALENGTH(PasswordHash) = 69
            AND SUBSTRING(PasswordHash,23,3) = '==:' AND RIGHT(PasswordHash,1) = '='
            AND PasswordHash COLLATE Latin1_General_100_BIN2 NOT LIKE '%[^A-Za-z0-9+/=:]%'))
    );

    CREATE TABLE dbo.RoomMembers (
        RoomID int NOT NULL REFERENCES dbo.Rooms(RoomID),
        UserID int NOT NULL REFERENCES dbo.Users(UserID),
        MemberState varchar(8) NOT NULL DEFAULT 'ACTIVE'
            CHECK (MemberState IN ('ACTIVE','LEFT','KICKED')),
        MutedUntil datetime2(3) NULL,
        PRIMARY KEY (RoomID, UserID)
    );
    CREATE INDEX IX_Members_User ON dbo.RoomMembers(UserID, MemberState);

    CREATE TABLE dbo.Messages (
        MessageID bigint IDENTITY PRIMARY KEY,
        RoomID int NOT NULL REFERENCES dbo.Rooms(RoomID),
        SenderID int NOT NULL REFERENCES dbo.Users(UserID),
        RecipientID int NULL REFERENCES dbo.Users(UserID),
        Body nvarchar(4000) COLLATE Latin1_General_100_CI_AS_SC NOT NULL,
        SentAt datetime2(3) NULL,
        LegacyMessageID bigint NULL,
        LegacyTime nvarchar(32) NULL,
        CHECK (LEN(TRIM(Body)) > 0),
        CHECK (RecipientID IS NULL OR RecipientID <> SenderID),
        CHECK ((LegacyMessageID IS NULL AND LegacyTime IS NULL AND SentAt IS NOT NULL)
            OR (LegacyMessageID IS NOT NULL AND LegacyMessageID > 0 AND SentAt IS NULL
                AND LegacyTime IS NOT NULL AND LEN(TRIM(LegacyTime)) > 0))
    );
    CREATE UNIQUE INDEX UX_Messages_Legacy ON dbo.Messages(RoomID, LegacyMessageID)
        WHERE LegacyMessageID IS NOT NULL;
    CREATE INDEX IX_Messages_GroupPage ON dbo.Messages(RoomID, MessageID DESC)
        WHERE RecipientID IS NULL;
    CREATE INDEX IX_Messages_Private ON dbo.Messages(RoomID, RecipientID, SenderID, MessageID DESC)
        WHERE RecipientID IS NOT NULL;

    CREATE TABLE dbo.Attachments (
        AttachmentID uniqueidentifier NOT NULL DEFAULT NEWID() PRIMARY KEY,
        RoomID int NOT NULL REFERENCES dbo.Rooms(RoomID),
        UploaderID int NOT NULL REFERENCES dbo.Users(UserID),
        FileName nvarchar(255) NOT NULL CHECK (LEN(TRIM(FileName)) > 0),
        StoragePath nvarchar(400) NOT NULL UNIQUE CHECK (LEN(TRIM(StoragePath)) > 0),
        SizeBytes bigint NOT NULL CHECK (SizeBytes BETWEEN 0 AND 209715200),
        Sha256 varbinary(32) NOT NULL CHECK (DATALENGTH(Sha256) = 32),
        UploadedAt datetime2(3) NOT NULL DEFAULT SYSUTCDATETIME()
    );

    CREATE TABLE dbo.RoomInvites (
        InviteID bigint IDENTITY PRIMARY KEY,
        RoomID int NOT NULL REFERENCES dbo.Rooms(RoomID),
        InviterID int NOT NULL REFERENCES dbo.Users(UserID),
        InviteeID int NOT NULL REFERENCES dbo.Users(UserID),
        InviteState varchar(10) NOT NULL DEFAULT 'PENDING'
            CHECK (InviteState IN ('PENDING','ACCEPTED','REVOKED','EXPIRED','DECLINED')),
        InvitedAt datetime2(3) NOT NULL DEFAULT SYSUTCDATETIME(),
        ExpiresAt datetime2(3) NULL,
        CHECK (InviterID <> InviteeID),
        CHECK (ExpiresAt IS NULL OR ExpiresAt > InvitedAt)
    );
    CREATE UNIQUE INDEX UX_Invites_Pending ON dbo.RoomInvites(RoomID, InviteeID)
        WHERE InviteState = 'PENDING';

    CREATE TABLE dbo.ModerationLogs (
        LogID bigint IDENTITY PRIMARY KEY,
        RoomID int NOT NULL REFERENCES dbo.Rooms(RoomID),
        ActorID int NOT NULL REFERENCES dbo.Users(UserID),
        TargetID int NOT NULL REFERENCES dbo.Users(UserID),
        ActionType varchar(10) NOT NULL CHECK (ActionType IN ('KICK','MUTE','UNMUTE','TRANSFER','INVITE')),
        OccurredAt datetime2(3) NOT NULL DEFAULT SYSUTCDATETIME(),
        Reason nvarchar(500) NULL,
        CHECK (ActorID <> TargetID)
    );
    CREATE INDEX IX_Logs_Room ON dbo.ModerationLogs(RoomID, OccurredAt DESC);
    EXEC sys.sp_addextendedproperty @name = N'GroupChatDB.DB01', @value = N'1';
    COMMIT;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0 ROLLBACK;
    THROW;
END CATCH;
