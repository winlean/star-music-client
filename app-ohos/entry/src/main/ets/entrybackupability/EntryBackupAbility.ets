import { hilog } from '@kit.PerformanceAnalysisKit';
import { BackupExtensionAbility, BundleVersion, fileIo } from '@kit.CoreFileKit';

const DOMAIN = 0x0000;
const TAG = 'StarMusicBackup';
const DB_FILE_NAME = 'star_music_v1.db';
const DB_SIDECARS = ['-wal', '-shm', '-journal'];
const BACKUP_DIR_NAME = 'backup';
const RESTORE_MARKER_NAME = '.backup_restored';

export default class EntryBackupAbility extends BackupExtensionAbility {
  private getAppFilesDir(): string {
    return this.context.getApplicationContext().filesDir;
  }

  private async exists(path: string): Promise<boolean> {
    try {
      return await fileIo.access(path);
    } catch (_err) {
      return false;
    }
  }

  private async removeDirQuietly(dirPath: string): Promise<void> {
    if (await this.exists(dirPath)) {
      try {
        await fileIo.rmdir(dirPath);
      } catch (err) {
        hilog.warn(DOMAIN, TAG, 'Failed to remove %{public}s: %{public}s', dirPath, String(err));
      }
    }
  }

  private async unlinkQuietly(filePath: string): Promise<void> {
    if (await this.exists(filePath)) {
      try {
        await fileIo.unlink(filePath);
      } catch (err) {
        hilog.warn(DOMAIN, TAG, 'Failed to unlink %{public}s: %{public}s', filePath, String(err));
      }
    }
  }

  private async copyFileAtomic(sourcePath: string, targetPath: string, tempPath: string): Promise<void> {
    await this.unlinkQuietly(tempPath);
    try {
      await fileIo.copyFile(sourcePath, tempPath);
      await fileIo.rename(tempPath, targetPath);
    } catch (err) {
      await this.unlinkQuietly(tempPath);
      throw err as Error;
    }
  }

  private async writeRestoreMarker(filesDir: string): Promise<void> {
    const tempPath = `${filesDir}/.${RESTORE_MARKER_NAME}.tmp`;
    const markerPath = `${filesDir}/${RESTORE_MARKER_NAME}`;
    await this.unlinkQuietly(tempPath);
    let file: fileIo.File | undefined = undefined;
    try {
      file = await fileIo.open(tempPath, fileIo.OpenMode.CREATE | fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.TRUNC);
      await fileIo.write(file.fd, '1');
      await fileIo.close(file.fd);
      file = undefined;
      await fileIo.rename(tempPath, markerPath);
    } catch (err) {
      if (file !== undefined) {
        try {
          await fileIo.close(file.fd);
        } catch (_closeErr) { /* ignore */ }
      }
      await this.unlinkQuietly(tempPath);
      throw err as Error;
    }
  }

  async onBackup(): Promise<void> {
    const filesDir = this.getAppFilesDir();
    const backupDir = `${filesDir}/${BACKUP_DIR_NAME}`;
    const sourceDb = `${filesDir}/${DB_FILE_NAME}`;
    await this.removeDirQuietly(backupDir);
    if (!(await this.exists(sourceDb))) {
      hilog.info(DOMAIN, TAG, 'onBackup skipped: database not created yet');
      return;
    }
    try {
      await fileIo.mkdir(backupDir);
      await fileIo.copyFile(sourceDb, `${backupDir}/${DB_FILE_NAME}`);
      for (const suffix of DB_SIDECARS) {
        const sidecar = `${sourceDb}${suffix}`;
        if (await this.exists(sidecar)) {
          await fileIo.copyFile(sidecar, `${backupDir}/${DB_FILE_NAME}${suffix}`);
        }
      }
      hilog.info(DOMAIN, TAG, 'onBackup staged database snapshot');
    } catch (err) {
      await this.removeDirQuietly(backupDir);
      hilog.error(DOMAIN, TAG, 'onBackup failed: %{public}s', String(err));
      throw err as Error;
    }
  }

  async onRestore(bundleVersion: BundleVersion): Promise<void> {
    const filesDir = this.getAppFilesDir();
    const backupDir = `${filesDir}/${BACKUP_DIR_NAME}`;
    const backupDb = `${backupDir}/${DB_FILE_NAME}`;
    if (!(await this.exists(backupDb))) {
      hilog.info(DOMAIN, TAG, 'onRestore skipped: no backup database found');
      return;
    }
    const targetDb = `${filesDir}/${DB_FILE_NAME}`;
    await this.copyFileAtomic(backupDb, targetDb, `${filesDir}/.${DB_FILE_NAME}.restore.tmp`);
    for (const suffix of DB_SIDECARS) {
      const backupSidecar = `${backupDb}${suffix}`;
      const targetSidecar = `${targetDb}${suffix}`;
      if (await this.exists(backupSidecar)) {
        await this.copyFileAtomic(backupSidecar, targetSidecar, `${filesDir}/.${DB_FILE_NAME}${suffix}.restore.tmp`);
      } else {
        await this.unlinkQuietly(targetSidecar);
      }
    }
    // 写入恢复标记：下次开库时在读取 auth/cache 前清理 HUKS 绑定的加密凭据与短期缓存。
    await this.writeRestoreMarker(filesDir);
    hilog.info(DOMAIN, TAG, 'onRestore completed from %{public}s', JSON.stringify(bundleVersion));
  }

  async onRelease(_scenario: number): Promise<void> {
    const backupDir = `${this.getAppFilesDir()}/${BACKUP_DIR_NAME}`;
    await this.removeDirQuietly(backupDir);
  }
}
