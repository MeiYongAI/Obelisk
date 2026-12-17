# Gson uses these instance fields as the on-disk schema for backups, battle
# history, activity snapshots and the equipped loadout. Keep generic signatures
# (via the default rules) and any no-arg constructors, but not unrelated methods.
-keep class com.mitahv.mobile.data.BackupScope,
            com.mitahv.mobile.data.DisplayBackup,
            com.mitahv.mobile.data.BattleReport,
            com.mitahv.mobile.data.BattleTotals,
            com.mitahv.mobile.data.BattleProgress,
            com.mitahv.mobile.data.BattleLoadout,
            com.mitahv.mobile.model.AppAppearance,
            com.mitahv.mobile.model.BattleEquipment,
            com.mitahv.mobile.model.EquippedHand {
    !static !transient <fields>;
    <init>();
}

# Gson looks up enum constants by their declared field names.
-keep enum com.mitahv.mobile.data.BattleOutcome,
           com.mitahv.mobile.model.BattleScene,
           com.mitahv.mobile.model.HvSite,
           com.mitahv.mobile.model.AppThemeMode,
           com.mitahv.mobile.model.AppFont,
           com.mitahv.mobile.model.ColorStyle {
    public static final ** *;
}
