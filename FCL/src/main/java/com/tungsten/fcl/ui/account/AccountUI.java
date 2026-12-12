package com.tungsten.fcl.ui.account;

import android.content.Context;
import android.view.View;
import android.widget.ListView;

import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.tungsten.fcl.R;
import com.tungsten.fcl.setting.Accounts;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fcllibrary.component.ui.FCLCommonUI;

import java.util.ArrayList;
import java.util.stream.Collectors;

public class AccountUI extends FCLCommonUI implements View.OnClickListener {

    private LinearLayoutCompat addOfflineAccount;
    private LinearLayoutCompat addMicrosoftAccount;
    private LinearLayoutCompat addLoginServer;

    private RecyclerView recyclerView;
    private AccountListAdapter accountListAdapter;
    private android.widget.TextView jojoSummary;
    private android.widget.ImageView jojoAvatar;
    private android.widget.EditText jojoSearch;
    private int jojoFilter;

    public AccountUI(Context context, int id) {
        super(context, id);
    }

    @Override
    public void onCreate() {
        super.onCreate();

        addOfflineAccount = findViewById(R.id.offline);
        addMicrosoftAccount = findViewById(R.id.microsoft);
        addLoginServer = findViewById(R.id.add_login_server);
        addOfflineAccount.setOnClickListener(this);
        addMicrosoftAccount.setOnClickListener(this);
        addLoginServer.setOnClickListener(this);

        recyclerView = findViewById(R.id.recycler_view);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));

        ListView serverListView = findViewById(R.id.server_list);
        serverListView.setAdapter(new ServerListAdapter(getContext()));

        if (com.tungsten.fcl.ui.AstraJojo37.enabled(getContext())) setupJojo();
        // 首次创建即刷新账户列表（原 onStart 生命周期，页面随重建重新初始化）
        loadAccounts();
    }

    private void setupJojo() {
        android.view.ViewGroup root = (android.view.ViewGroup)getContentView();
        android.view.ViewGroup side = (android.view.ViewGroup)addOfflineAccount.getParent();
        com.tungsten.fcl.ui.AstraJojo37.panel(root,3);
        com.tungsten.fcl.ui.AstraJojo37.panel(side,0);
        com.tungsten.fcl.ui.AstraJojo37.textTree(side);
        for (View v : new View[]{addOfflineAccount,addMicrosoftAccount,addLoginServer}) com.tungsten.fcl.ui.AstraJojo37.button(v,false);
        jojoAvatar=new android.widget.ImageView(getContext());
        int avatarSize=com.tungsten.fcl.ui.AstraJojo37.dp(getContext(),48);
        androidx.appcompat.widget.LinearLayoutCompat.LayoutParams ap=new androidx.appcompat.widget.LinearLayoutCompat.LayoutParams(avatarSize,avatarSize);
        ap.gravity=android.view.Gravity.CENTER_HORIZONTAL;side.addView(jojoAvatar,0,ap);
        jojoSummary=com.tungsten.fcl.ui.AstraJojo37.heading(getContext(),"Conta selecionada",14);
        side.addView(jojoSummary,1);
        android.widget.LinearLayout main=new android.widget.LinearLayout(getContext());main.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.view.ViewGroup.LayoutParams original=recyclerView.getLayoutParams();
        root.removeView(recyclerView);root.addView(main,original);
        com.tungsten.fcl.ui.AstraJojo37.rightSidebar(side,main);
        main.addView(com.tungsten.fcl.ui.AstraJojo37.heading(getContext(),"Gerenciamento de Contas",22));
        main.addView(com.tungsten.fcl.ui.AstraJojo37.description(getContext(),"Adicione, selecione e gerencie suas contas do Minecraft."));
        android.widget.LinearLayout filters=new android.widget.LinearLayout(getContext());
        String[] names={"Todas","Offline","Microsoft"};
        for(int i=0;i<names.length;i++){
            final int type=i;android.widget.Button b=new android.widget.Button(getContext());b.setText(names[i]);b.setAllCaps(false);
            com.tungsten.fcl.ui.AstraJojo37.button(b,i==0);
            b.setOnClickListener(v->{jojoFilter=type;for(int j=0;j<filters.getChildCount();j++)com.tungsten.fcl.ui.AstraJojo37.button(filters.getChildAt(j),j==type);loadAccounts();});
            filters.addView(b,new android.widget.LinearLayout.LayoutParams(0,-2,1));
        }
        main.addView(filters);
        jojoSearch=new android.widget.EditText(getContext());jojoSearch.setSingleLine(true);jojoSearch.setHint("Buscar conta...");jojoSearch.setTextColor(com.tungsten.fcl.ui.AstraJojo37.WHITE);jojoSearch.setHintTextColor(com.tungsten.fcl.ui.AstraJojo37.MUTED);
        com.tungsten.fcl.ui.AstraJojo37.panel(jojoSearch,0);main.addView(jojoSearch);
        jojoSearch.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){loadAccounts();}
        });
        main.addView(recyclerView,new android.widget.LinearLayout.LayoutParams(-1,0,1));
    }

    public void loadAccounts() {
        ArrayList<AccountListItem> accountList = Accounts.getAccounts().stream()
                .map(account -> new AccountListItem(getContext(), account))
                .collect(Collectors.toCollection(ArrayList::new));
        if(jojoSummary!=null){
            AccountListItem selected=accountList.stream().filter(i->i.getAccount()==Accounts.getSelectedAccount()).findFirst().orElse(null);
            jojoSummary.setText(selected==null?"Nenhuma conta selecionada":selected.getTitle().get()+"\n"+selected.getSubtitle().get());
            jojoAvatar.setImageDrawable(selected==null?null:selected.getImage().get());
            String query=jojoSearch.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            accountList.removeIf(i->(jojoFilter==1&&!(i.getAccount() instanceof com.tungsten.fclcore.auth.offline.OfflineAccount))||(jojoFilter==2&&!(i.getAccount() instanceof com.tungsten.fclcore.auth.microsoft.MicrosoftAccount))||(!query.isEmpty()&&!String.valueOf(i.getTitle().get()).toLowerCase(java.util.Locale.ROOT).contains(query)));
        }
        if (accountListAdapter == null) {
            accountListAdapter = new AccountListAdapter(getContext(), accountList);
            recyclerView.setAdapter(accountListAdapter);
        } else {
            accountListAdapter.refresh(accountList);
        }
    }

    @Override
    public void onClick(View view) {
        if (view == addOfflineAccount) {
            CreateAccountDialog dialog = new CreateAccountDialog(getContext(), Accounts.FACTORY_OFFLINE);
            dialog.show();
        }
        if (view == addMicrosoftAccount) {
            CreateAccountDialog dialog = new CreateAccountDialog(getContext(), Accounts.FACTORY_MICROSOFT);
            dialog.show();
        }
        if (view == addLoginServer) {
            AddAuthlibInjectorServerDialog dialog = new AddAuthlibInjectorServerDialog(getContext());
            dialog.show();
        }
    }

}
