//! On a list, the assignee pickers offer only the people and agents added to it (ADEV-1205, core
//! ADEV-1190).
//!
//! The rule is `astrid_core::rows::assignee` and is specified there. This locks it **at the pin**,
//! through the two commands the app's pickers send: `assigneeOptions` with a task (task details) and
//! `quickAddDefaults` with a list (quick add). A pin moved back to a core without the rule fails
//! here. astrid-windows holds the same test over the same commands.

use std::sync::Arc;

use astrid_core::api::StubTransport;
use astrid_core::app::{App, Config};
use astrid_core::model::User;
use astrid_core::platform::{MemorySecureStore, SystemClock};
use serde_json::{json, Value};

async fn call(app: &App, command: Value) -> Value {
    serde_json::from_str(&app.run_json(&command.to_string()).await).expect("valid JSON")
}

/// An account with two connected agents and one that is not. `l1` has the connected Claude and the
/// unconnected Muse on it; nobody added Codex.
async fn app() -> App {
    let config: Config = serde_json::from_value(json!({
        "cachePath": ":memory:",
        "baseUrl": "https://astrid.invalid",
    }))
    .expect("the app's config shape");
    let app = App::with_parts(
        &config,
        Arc::new(MemorySecureStore::new()),
        Arc::new(StubTransport::new()),
        Arc::new(SystemClock),
    )
    .expect("an in-memory cache always opens");
    app.store()
        .set_metadata("account.current-user", r#"{"id":"me","name":"Jon"}"#)
        .expect("stores");

    let agent = |id: &str, name: &str, connected: bool| json!({ "id": id, "name": name, "isAIAgent": true, "isConnected": connected });
    let claude = agent("a-claude", "Claude", true);
    let codex = agent("a-codex", "Codex", true);
    let muse = agent("a-muse", "Muse", false);
    let seeded = call(
        &app,
        json!({
            "kind": "seedCache",
            "tasks": [
                { "id": "on-list", "title": "On the list", "listIds": ["l1"], "lists": [{ "id": "l1", "name": "Work" }] },
                { "id": "loose", "title": "On no list" },
            ],
            "lists": [{
                "id": "l1", "name": "Work",
                "ownerId": "me",
                "owner": { "id": "me", "name": "Jon" },
                "listMembers": [
                    { "userId": "zoe", "role": "member", "user": { "id": "zoe", "name": "Zoe" } },
                    { "userId": "a-claude", "role": "member", "user": claude },
                    { "userId": "a-muse", "role": "member", "user": muse },
                ],
            }],
        }),
    )
    .await;
    assert_eq!(seeded["value"]["seeded"], true, "{seeded}");
    for user in [claude, codex, muse] {
        let user: User = serde_json::from_value(user).expect("a user");
        app.store().upsert_users(&[user]).expect("stores");
    }
    app
}

/// Each offered person's id, with whether they can be picked. Unassigned is left out.
fn offered(answer: &Value) -> Vec<(&str, bool)> {
    answer["value"]["options"]
        .as_array()
        .unwrap_or_else(|| panic!("no options: {answer}"))
        .iter()
        .filter_map(|option| Some((option["userId"].as_str()?, option["isAssignable"] == true)))
        .collect()
}

const ON_THE_LIST: [(&str, bool); 4] = [
    ("a-claude", true),
    ("a-muse", false),
    ("me", true),
    ("zoe", true),
];

#[tokio::test]
async fn adev_1205_a_task_on_a_list_offers_only_that_lists_people_and_agents() {
    let app = app().await;
    let answer = call(
        &app,
        json!({ "kind": "assigneeOptions", "taskId": "on-list" }),
    )
    .await;
    assert_eq!(
        offered(&answer),
        ON_THE_LIST,
        "Codex is connected but nobody added it; Muse was added, and is drawn as not connected"
    );
}

#[tokio::test]
async fn adev_1205_quick_add_on_a_list_offers_the_same_in_the_same_order() {
    let app = app().await;
    let answer = call(&app, json!({ "kind": "quickAddDefaults", "listId": "l1" })).await;
    assert_eq!(offered(&answer), ON_THE_LIST);
}

#[tokio::test]
async fn adev_1205_a_task_on_no_list_still_offers_you_and_your_connected_agents() {
    let app = app().await;
    let answer = call(
        &app,
        json!({ "kind": "assigneeOptions", "taskId": "loose" }),
    )
    .await;
    assert_eq!(
        offered(&answer),
        [("a-claude", true), ("a-codex", true), ("me", true)]
    );
}
