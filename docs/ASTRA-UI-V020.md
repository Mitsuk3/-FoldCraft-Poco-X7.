# Astra Launcher V0.20 — Midnight Violet

First implementation pass of the reference redesign in Android. Shared theme, card/dialog backgrounds, tab/button styles, main navigation and home banner. Original navigation and binding IDs retained. No intended change to Minecraft game logic or updater. This is not a complete individual redesign. The branch is not a release; build and real device testing are pending.

## XML inventory

196 XML layout files in the V0.19 baseline. 11 modified directly; remaining 185 require individual review. Shared styling can affect layouts that use the updated components, but coverage is not established.

| Layout | State |
|---|---|
| `activity_crash.xml` | Individual review pending |
| `activity_file_browser.xml` | Individual review pending |
| `activity_jvm.xml` | Individual review pending |
| `activity_jvm_crash.xml` | Individual review pending |
| `activity_main.xml` | Edited, device QA pending |
| `activity_shell.xml` | Individual review pending |
| `activity_splash.xml` | Individual review pending |
| `activity_web.xml` | Individual review pending |
| `dialog_add_authlib_injector_server.xml` | Individual review pending |
| `dialog_add_button_style.xml` | Individual review pending |
| `dialog_add_direction_style.xml` | Individual review pending |
| `dialog_add_input_text.xml` | Individual review pending |
| `dialog_add_profile.xml` | Individual review pending |
| `dialog_alert.xml` | Individual review pending |
| `dialog_animation_switch.xml` | Individual review pending |
| `dialog_bind_group.xml` | Individual review pending |
| `dialog_changelog.xml` | Individual review pending |
| `dialog_character_selector.xml` | Individual review pending |
| `dialog_color_picker.xml` | Individual review pending |
| `dialog_controller_info.xml` | Individual review pending |
| `dialog_controller_upload.xml` | Individual review pending |
| `dialog_create_account.xml` | Individual review pending |
| `dialog_delete_version.xml` | Individual review pending |
| `dialog_download_addon.xml` | Individual review pending |
| `dialog_download_controllor.xml` | Individual review pending |
| `dialog_duplicate_version.xml` | Individual review pending |
| `dialog_edit.xml` | Individual review pending |
| `dialog_edit_view.xml` | Individual review pending |
| `dialog_edit_view_group.xml` | Individual review pending |
| `dialog_favorite_batch.xml` | Individual review pending |
| `dialog_favorite_batch_item.xml` | Individual review pending |
| `dialog_full_edit.xml` | Individual review pending |
| `dialog_full_image.xml` | Individual review pending |
| `dialog_gamepad_map.xml` | Individual review pending |
| `dialog_gamepad_mode_prompt.xml` | Individual review pending |
| `dialog_group_manage.xml` | Individual review pending |
| `dialog_group_manage_item.xml` | Individual review pending |
| `dialog_group_selection.xml` | Individual review pending |
| `dialog_input_invite_code.xml` | Individual review pending |
| `dialog_item_selection.xml` | Individual review pending |
| `dialog_itembar_setting.xml` | Individual review pending |
| `dialog_manage_button_style.xml` | Individual review pending |
| `dialog_manage_direction_style.xml` | Individual review pending |
| `dialog_manage_java.xml` | Individual review pending |
| `dialog_manage_view_groups.xml` | Individual review pending |
| `dialog_microsoft_account_skin.xml` | Individual review pending |
| `dialog_miolibpatcher.xml` | Individual review pending |
| `dialog_mod_info.xml` | Individual review pending |
| `dialog_modpack_selection.xml` | Individual review pending |
| `dialog_modpack_url.xml` | Individual review pending |
| `dialog_multiplyer_menu.xml` | Individual review pending |
| `dialog_offline_account_skin.xml` | Individual review pending |
| `dialog_open_folder.xml` | Individual review pending |
| `dialog_quick_input.xml` | Individual review pending |
| `dialog_relogin_oauth.xml` | Individual review pending |
| `dialog_relogin_password.xml` | Individual review pending |
| `dialog_rename_version.xml` | Individual review pending |
| `dialog_renderer_advanced.xml` | Individual review pending |
| `dialog_renderer_env.xml` | Individual review pending |
| `dialog_renderer_override.xml` | Individual review pending |
| `dialog_renderer_select.xml` | Individual review pending |
| `dialog_rollback_mod.xml` | Individual review pending |
| `dialog_select_controller.xml` | Individual review pending |
| `dialog_select_keycode.xml` | Individual review pending |
| `dialog_skip_login.xml` | Individual review pending |
| `dialog_task.xml` | Individual review pending |
| `dialog_tip_relogin.xml` | Individual review pending |
| `dialog_translation.xml` | Individual review pending |
| `dialog_update.xml` | Individual review pending |
| `dialog_vulkan_check.xml` | Individual review pending |
| `dialog_world_export.xml` | Individual review pending |
| `dialog_world_name.xml` | Individual review pending |
| `fragment_eula.xml` | Individual review pending |
| `fragment_runtime.xml` | Individual review pending |
| `item_about.xml` | Individual review pending |
| `item_about_desc.xml` | Individual review pending |
| `item_account.xml` | Individual review pending |
| `item_account_cape.xml` | Individual review pending |
| `item_animation.xml` | Individual review pending |
| `item_authlib_injector_server.xml` | Individual review pending |
| `item_bind_group.xml` | Individual review pending |
| `item_button_style.xml` | Individual review pending |
| `item_character.xml` | Individual review pending |
| `item_check_box_tree.xml` | Individual review pending |
| `item_control_edit_bar_button.xml` | Individual review pending |
| `item_controller_editable.xml` | Individual review pending |
| `item_controller_screenshot.xml` | Individual review pending |
| `item_controller_selectable.xml` | Individual review pending |
| `item_datapack.xml` | Individual review pending |
| `item_direction_style.xml` | Individual review pending |
| `item_download_task.xml` | Individual review pending |
| `item_favorite.xml` | Individual review pending |
| `item_file_browser.xml` | Individual review pending |
| `item_gamepad_map.xml` | Individual review pending |
| `item_input_text.xml` | Individual review pending |
| `item_launcher_setting_button.xml` | Individual review pending |
| `item_launcher_setting_seekbar.xml` | Individual review pending |
| `item_launcher_setting_spinner.xml` | Individual review pending |
| `item_launcher_setting_threads.xml` | Individual review pending |
| `item_local_mod.xml` | Individual review pending |
| `item_manage.xml` | Individual review pending |
| `item_manage_java.xml` | Individual review pending |
| `item_menu_button.xml` | Individual review pending |
| `item_menu_control_group.xml` | Individual review pending |
| `item_menu_seekbar.xml` | Individual review pending |
| `item_menu_spinner.xml` | Individual review pending |
| `item_menu_switch.xml` | Individual review pending |
| `item_mod_version.xml` | Individual review pending |
| `item_plugin.xml` | Individual review pending |
| `item_profile.xml` | Individual review pending |
| `item_remote_mod.xml` | Individual review pending |
| `item_remote_version.xml` | Individual review pending |
| `item_renderer_override.xml` | Individual review pending |
| `item_renderer_select.xml` | Individual review pending |
| `item_resource_pack.xml` | Individual review pending |
| `item_screenshot_path.xml` | Individual review pending |
| `item_shader_pack.xml` | Individual review pending |
| `item_spinner_auto_tint.xml` | Individual review pending |
| `item_spinner_dropdown.xml` | Individual review pending |
| `item_spinner_theme_color.xml` | Individual review pending |
| `item_task_progress.xml` | Individual review pending |
| `item_task_stage.xml` | Individual review pending |
| `item_terracotta_profile.xml` | Individual review pending |
| `item_text.xml` | Individual review pending |
| `item_translation.xml` | Individual review pending |
| `item_update_mod.xml` | Individual review pending |
| `item_version.xml` | Individual review pending |
| `item_version_setting_edit.xml` | Individual review pending |
| `item_version_setting_icon.xml` | Individual review pending |
| `item_version_setting_memory.xml` | Individual review pending |
| `item_version_setting_switch.xml` | Individual review pending |
| `item_version_setting_value.xml` | Individual review pending |
| `item_version_switch.xml` | Individual review pending |
| `item_view_group.xml` | Individual review pending |
| `item_world.xml` | Individual review pending |
| `menu_left.xml` | Individual review pending |
| `menu_right.xml` | Individual review pending |
| `page_controller_download.xml` | Individual review pending |
| `page_controller_manager.xml` | Individual review pending |
| `page_controller_repo.xml` | Individual review pending |
| `page_controller_upload.xml` | Individual review pending |
| `page_datapack_list.xml` | Individual review pending |
| `page_download.xml` | Individual review pending |
| `page_download_addon.xml` | Individual review pending |
| `page_download_addon_info.xml` | Individual review pending |
| `page_download_addon_version.xml` | Individual review pending |
| `page_download_favorite.xml` | Individual review pending |
| `page_install_version.xml` | Individual review pending |
| `page_installer.xml` | Individual review pending |
| `page_manage_auto_install.xml` | Individual review pending |
| `page_manage_mod.xml` | Edited, device QA pending |
| `page_manage_resource_pack.xml` | Edited, device QA pending |
| `page_manage_shader_pack.xml` | Edited, device QA pending |
| `page_manage_version.xml` | Edited, device QA pending |
| `page_manage_world.xml` | Edited, device QA pending |
| `page_manage_world_info.xml` | Individual review pending |
| `page_mod_update.xml` | Individual review pending |
| `page_modpack.xml` | Individual review pending |
| `page_modpack_file.xml` | Individual review pending |
| `page_modpack_info.xml` | Individual review pending |
| `page_modpack_selection.xml` | Individual review pending |
| `page_modpack_type.xml` | Individual review pending |
| `page_setting_list.xml` | Individual review pending |
| `page_version_list.xml` | Individual review pending |
| `popup_version_switch.xml` | Individual review pending |
| `ui_account.xml` | Individual review pending |
| `ui_controller.xml` | Individual review pending |
| `ui_download.xml` | Edited, device QA pending |
| `ui_main.xml` | Edited, device QA pending |
| `ui_manage.xml` | Edited, device QA pending |
| `ui_multiplayer.xml` | Edited, device QA pending |
| `ui_setting.xml` | Edited, device QA pending |
| `ui_version.xml` | Individual review pending |
| `view_button_style.xml` | Individual review pending |
| `view_create_account_external.xml` | Individual review pending |
| `view_create_account_microsoft.xml` | Individual review pending |
| `view_create_account_offline.xml` | Individual review pending |
| `view_direction_style_button.xml` | Individual review pending |
| `view_direction_style_rocker.xml` | Individual review pending |
| `view_download_panel.xml` | Individual review pending |
| `view_edit_button_event.xml` | Individual review pending |
| `view_edit_button_event_child.xml` | Individual review pending |
| `view_edit_button_info.xml` | Individual review pending |
| `view_edit_direction_event.xml` | Individual review pending |
| `view_edit_direction_info.xml` | Individual review pending |
| `view_game_menu.xml` | Individual review pending |
| `view_installer_item.xml` | Individual review pending |
| `view_jar_executor_menu.xml` | Individual review pending |
| `view_keyboard.xml` | Individual review pending |
| `view_login_progress.xml` | Individual review pending |
| `view_mod_screenshot.xml` | Individual review pending |
| `view_multiplayer_exception.xml` | Individual review pending |
| `view_multiplayer_host_guest_ok.xml` | Individual review pending |
| `view_multiplayer_scanning.xml` | Individual review pending |
| `view_multiplayer_starting.xml` | Individual review pending |
| `view_multiplayer_waiting.xml` | Individual review pending |

## Next steps

- Complete reference dashboard layout, dynamic banners and artwork, account and instance panels; make per-module navigation direct.
- Redesign secondary screens, all dialogs, list rows, installer, controls, shader manager, account and file browser.
- Verify XML and bindings through Android build, visually test each screen at device resolutions, and preserve updates and multiplayer behavior.
- Confirm release APK signature before publication to existing update channel.
