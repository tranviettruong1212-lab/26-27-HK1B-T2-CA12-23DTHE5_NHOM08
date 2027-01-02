SET NOCOUNT ON;
IF (SELECT COUNT(*) FROM sys.tables WHERE schema_id=SCHEMA_ID('dbo')) <> 7
    THROW 51010, 'Missing schema', 1;
IF EXISTS (SELECT 1 FROM sys.foreign_keys WHERE is_disabled=1 OR is_not_trusted=1)
    THROW 51011, 'Inactive FK', 1;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='IX_Messages_GroupPage' AND is_disabled=0)
    THROW 51012, 'Missing group index', 1;

DECLARE @out TABLE (part sysname, n bigint, digest varbinary(32));
INSERT @out SELECT 'columns',COUNT(*),HASHBYTES('SHA2_256',(
    SELECT t.name AS tbl,c.column_id,c.name,c.user_type_id,c.max_length,c.precision,c.scale,
           c.is_nullable,c.collation_name,c.is_identity,d.definition
    FROM sys.tables t JOIN sys.columns c ON t.object_id=c.object_id
    LEFT JOIN sys.default_constraints d ON c.default_object_id=d.object_id
    ORDER BY t.name,c.column_id FOR JSON PATH, INCLUDE_NULL_VALUES))
    FROM sys.columns WHERE object_id IN (SELECT object_id FROM sys.tables);
INSERT @out SELECT 'FK',COUNT(*),HASHBYTES('SHA2_256',(
    SELECT f.name,f.delete_referential_action,f.update_referential_action,k.*
    FROM sys.foreign_keys f JOIN sys.foreign_key_columns k ON f.object_id=k.constraint_object_id
    ORDER BY f.name,k.constraint_column_id FOR JSON PATH)) FROM sys.foreign_keys;
INSERT @out SELECT 'indexes',COUNT(*),HASHBYTES('SHA2_256',(
    SELECT i.name,i.type,i.is_unique,i.is_primary_key,i.is_disabled,i.filter_definition,k.*
    FROM sys.indexes i JOIN sys.index_columns k ON i.object_id=k.object_id AND i.index_id=k.index_id
    JOIN sys.tables t ON t.object_id=i.object_id
    ORDER BY t.name,i.index_id,k.index_column_id FOR JSON PATH, INCLUDE_NULL_VALUES))
    FROM sys.indexes WHERE object_id IN (SELECT object_id FROM sys.tables);
INSERT @out SELECT 'checks',COUNT(*),HASHBYTES('SHA2_256',(
    SELECT name,parent_object_id,definition,is_disabled,is_not_trusted FROM sys.check_constraints
    ORDER BY name FOR JSON PATH)) FROM sys.check_constraints;
INSERT @out SELECT 'Users',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.Users ORDER BY UserID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.Users;
INSERT @out SELECT 'Rooms',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.Rooms ORDER BY RoomID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.Rooms;
INSERT @out SELECT 'RoomMembers',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.RoomMembers ORDER BY RoomID,UserID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.RoomMembers;
INSERT @out SELECT 'Messages',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.Messages ORDER BY MessageID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.Messages;
INSERT @out SELECT 'Attachments',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.Attachments ORDER BY AttachmentID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.Attachments;
INSERT @out SELECT 'RoomInvites',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.RoomInvites ORDER BY InviteID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.RoomInvites;
INSERT @out SELECT 'ModerationLogs',COUNT_BIG(*),HASHBYTES('SHA2_256',(
    SELECT * FROM dbo.ModerationLogs ORDER BY LogID FOR JSON PATH, INCLUDE_NULL_VALUES)) FROM dbo.ModerationLogs;
SELECT part,n,CONVERT(varchar(64),digest,2) FROM @out ORDER BY part;
