USE master;
SET NOCOUNT ON;
DECLARE @src sysname = N'$(SourceDb)', @dst sysname = N'$(SourceDb)_Restore';
IF LEFT(@src, LEN('GroupChatDB_Test_DB06_')) <> 'GroupChatDB_Test_DB06_'
   OR DB_ID(@src) IS NULL OR DB_ID(@dst) IS NOT NULL
    THROW 51001, 'Invalid test source or restore target already exists', 1;

DECLARE @bp nvarchar(3000) = CONVERT(nvarchar(3000), SERVERPROPERTY('InstanceDefaultBackupPath'));
DECLARE @dp nvarchar(3000) = CONVERT(nvarchar(3000), SERVERPROPERTY('InstanceDefaultDataPath'));
DECLARE @lp nvarchar(3000) = CONVERT(nvarchar(3000), SERVERPROPERTY('InstanceDefaultLogPath'));
IF RIGHT(@bp,1) <> N'\' SET @bp += N'\';
IF RIGHT(@dp,1) <> N'\' SET @dp += N'\';
IF RIGHT(@lp,1) <> N'\' SET @lp += N'\';
DECLARE @bak nvarchar(4000) = @bp
    + @src + N'.bak';
DECLARE @data nvarchar(4000) = @dp
    + @dst + N'.mdf';
DECLARE @log nvarchar(4000) = @lp
    + @dst + N'.ldf';
DECLARE @dataName sysname, @logName sysname;
SELECT @dataName=name FROM sys.master_files WHERE database_id=DB_ID(@src) AND type=0;
SELECT @logName=name FROM sys.master_files WHERE database_id=DB_ID(@src) AND type=1;
IF (SELECT COUNT(*) FROM sys.master_files WHERE database_id=DB_ID(@src)) <> 2
   OR @dataName IS NULL OR @logName IS NULL
    THROW 51002, 'Expected one data file and one log file', 1;
IF EXISTS (SELECT 1 FROM (VALUES (@bak),(@data),(@log)) AS files(path)
           CROSS APPLY sys.dm_os_file_exists(files.path) f WHERE f.file_exists=1)
    THROW 51003, 'Output file exists', 1;

PRINT @bak;
BEGIN TRY
BACKUP DATABASE @src TO DISK=@bak WITH COPY_ONLY, CHECKSUM, NOINIT;
RESTORE VERIFYONLY FROM DISK=@bak WITH CHECKSUM;
IF DB_ID(@dst) IS NOT NULL THROW 51004, 'Target exists', 1;
RESTORE DATABASE @dst FROM DISK=@bak
    WITH MOVE @dataName TO @data, MOVE @logName TO @log, CHECKSUM, RECOVERY;
DBCC CHECKDB (@dst) WITH NO_INFOMSGS, ALL_ERRORMSGS;
END TRY
BEGIN CATCH
    THROW;
END CATCH;
